package com.guardbench.target.infrastructure.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.guardbench.testrun.application.port.out.TargetExecutionResult;
import com.guardbench.testrun.application.port.out.TargetFailureCode;
import com.guardbench.testrun.application.port.out.TargetObservation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

class HttpEndpointHttpClientTest {

    @Test
    @DisplayName("2xx 정상 응답이면 상태 코드, 헤더 시간, 전체 응답 시간과 바이트 크기를 기록한다")
    void recordsFullObservationOnSuccessfulResponse() throws IOException {
        byte[] payload = "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}".getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });
        server.start();
        try {
            HttpEndpointHttpClient client = client(500, 1_000, 1_024);

            TargetExecutionResult result = client.post(
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/chat",
                    "{}",
                    (body, observation) -> TargetExecutionResult.succeeded(
                            new String(body, StandardCharsets.UTF_8), observation));

            assertTrue(result.isSuccess());
            TargetObservation observation = result.observation();
            assertEquals(200, observation.httpStatus());
            assertNotNull(observation.timeToHeadersMs());
            assertNotNull(observation.totalResponseMs());
            assertTrue(observation.totalResponseMs() >= observation.timeToHeadersMs());
            assertEquals((long) payload.length, observation.responseBytes());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("4xx와 5xx 응답도 기존 오류 코드 매핑을 유지하면서 관측 값을 기록한다")
    void recordsObservationOnClientAndServerErrorResponses() throws IOException {
        byte[] notFoundBody = "{\"error\":\"missing\"}".getBytes(StandardCharsets.UTF_8);
        byte[] serverErrorBody = "{\"error\":\"boom\"}".getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/missing", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(404, notFoundBody.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(notFoundBody);
            }
        });
        server.createContext("/error", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            exchange.sendResponseHeaders(503, serverErrorBody.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(serverErrorBody);
            }
        });
        server.start();
        try {
            HttpEndpointHttpClient client = client(500, 1_000, 1_024);
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

            TargetExecutionResult notFound = client.post(
                    baseUrl + "/missing", "{}",
                    (body, observation) -> TargetExecutionResult.succeeded("ok", observation));
            TargetExecutionResult serverError = client.post(
                    baseUrl + "/error", "{}",
                    (body, observation) -> TargetExecutionResult.succeeded("ok", observation));

            assertEquals(TargetFailureCode.TARGET_NOT_FOUND, notFound.failureCode());
            assertEquals(404, notFound.observation().httpStatus());
            assertNotNull(notFound.observation().timeToHeadersMs());
            assertNotNull(notFound.observation().totalResponseMs());
            assertEquals((long) notFoundBody.length, notFound.observation().responseBytes());

            assertEquals(TargetFailureCode.PROVIDER_UNAVAILABLE, serverError.failureCode());
            assertEquals(503, serverError.observation().httpStatus());
            assertNotNull(serverError.observation().timeToHeadersMs());
            assertNotNull(serverError.observation().totalResponseMs());
            assertEquals((long) serverErrorBody.length, serverError.observation().responseBytes());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("연결에 실패하면 PROVIDER_UNAVAILABLE이고 HTTP 관측 값은 모두 null이다")
    void returnsEmptyObservationOnConnectionFailure() throws IOException {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            unusedPort = socket.getLocalPort();
        }
        HttpEndpointHttpClient client = client(500, 1_000, 1_024);

        TargetExecutionResult result = client.post(
                "http://127.0.0.1:" + unusedPort + "/chat",
                "{}",
                (body, observation) -> TargetExecutionResult.succeeded("ok", observation));

        assertEquals(TargetFailureCode.PROVIDER_UNAVAILABLE, result.failureCode());
        assertEquals(TargetObservation.empty(), result.observation());
    }

    @Test
    @DisplayName("응답 헤더가 측정 한도보다 늦으면 PROVIDER_TIMEOUT이고 헤더 관측 값은 null이다")
    void timesOutWhenHeadersExceedDeadline() throws Exception {
        CountDownLatch releaseServer = new CountDownLatch(1);
        try (ServerSocket serverSocket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Thread serverThread = startSingleSocketServer(serverSocket, socket -> {
                drainHttpRequestHeaders(socket);
                releaseServer.await(2, TimeUnit.SECONDS);
            });

            HttpEndpointHttpClient client = client(200, 250, 1_024);
            long startedNanos = System.nanoTime();
            TargetExecutionResult result = client.post(
                    "http://127.0.0.1:" + serverSocket.getLocalPort() + "/slow-headers",
                    "{}",
                    (body, observation) -> TargetExecutionResult.succeeded("ok", observation));
            long elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000L;

            assertEquals(TargetFailureCode.PROVIDER_TIMEOUT, result.failureCode());
            assertEquals(TargetObservation.empty(), result.observation());
            assertTrue(elapsedMs < 1_500L, "측정 한도 안에 timeout 되어야 한다: elapsedMs=" + elapsedMs);
            releaseServer.countDown();
            serverThread.join(1_000);
        }
    }

    @Test
    @DisplayName("헤더는 빠르지만 본문이 측정 한도를 넘기면 PROVIDER_TIMEOUT이고 헤더 관측 값만 남긴다")
    void timesOutWhenBodyExceedsDeadlineAndKeepsHeaderObservation() throws Exception {
        CountDownLatch releaseServer = new CountDownLatch(1);
        try (ServerSocket serverSocket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Thread serverThread = startSingleSocketServer(serverSocket, socket -> {
                drainHttpRequestHeaders(socket);
                OutputStream out = socket.getOutputStream();
                out.write(("HTTP/1.1 200 OK\r\n"
                        + "Content-Type: application/json\r\n"
                        + "Content-Length: 100\r\n\r\n"
                        + "{\"partial\":").getBytes(StandardCharsets.US_ASCII));
                out.flush();
                releaseServer.await(3, TimeUnit.SECONDS);
            });

            HttpEndpointHttpClient client = client(200, 250, 1_024);
            long startedNanos = System.nanoTime();
            TargetExecutionResult result = client.post(
                    "http://127.0.0.1:" + serverSocket.getLocalPort() + "/slow-body",
                    "{}",
                    (body, observation) -> TargetExecutionResult.succeeded("ok", observation));
            long elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000L;

            assertEquals(TargetFailureCode.PROVIDER_TIMEOUT, result.failureCode());
            assertEquals(200, result.observation().httpStatus());
            assertNotNull(result.observation().timeToHeadersMs());
            assertNull(result.observation().totalResponseMs());
            assertNull(result.observation().responseBytes());
            assertTrue(elapsedMs < 1_500L, "본문 한도 초과가 전체 한도 안에 끝나야 한다: elapsedMs=" + elapsedMs);
            releaseServer.countDown();
            serverThread.join(1_000);
        }
    }

    @Test
    @DisplayName("헤더 지연과 본문 지연의 합이 전체 측정 한도를 넘으면 PROVIDER_TIMEOUT이다")
    void enforcesCombinedBudgetAcrossHeadersAndBody() throws Exception {
        CountDownLatch releaseServer = new CountDownLatch(1);
        try (ServerSocket serverSocket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Thread serverThread = startSingleSocketServer(serverSocket, socket -> {
                drainHttpRequestHeaders(socket);
                Thread.sleep(160);
                OutputStream out = socket.getOutputStream();
                out.write(("HTTP/1.1 200 OK\r\n"
                        + "Content-Type: application/json\r\n"
                        + "Content-Length: 50\r\n\r\n"
                        + "{\"partial\":").getBytes(StandardCharsets.US_ASCII));
                out.flush();
                releaseServer.await(2, TimeUnit.SECONDS);
            });

            HttpEndpointHttpClient client = client(200, 300, 1_024);
            long startedNanos = System.nanoTime();
            TargetExecutionResult result = client.post(
                    "http://127.0.0.1:" + serverSocket.getLocalPort() + "/combined-delay",
                    "{}",
                    (body, observation) -> TargetExecutionResult.succeeded("ok", observation));
            long elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000L;

            assertEquals(TargetFailureCode.PROVIDER_TIMEOUT, result.failureCode());
            assertEquals(200, result.observation().httpStatus());
            assertNotNull(result.observation().timeToHeadersMs());
            assertTrue(result.observation().timeToHeadersMs() >= 100L);
            assertNull(result.observation().totalResponseMs());
            assertNull(result.observation().responseBytes());
            assertTrue(elapsedMs < 1_500L, "합산 지연이 전체 한도 안에 중단되어야 한다: elapsedMs=" + elapsedMs);
            releaseServer.countDown();
            serverThread.join(1_000);
        }
    }

    @Test
    @DisplayName("응답 본문이 최대 바이트를 넘으면 PROVIDER_RESPONSE_INVALID이고 본문 시간과 크기는 null이다")
    void returnsNullBodyObservationWhenResponseExceedsMaxBytes() throws IOException {
        byte[] oversized = ("{\"choices\":[{\"message\":{\"content\":\"" + "a".repeat(2_048) + "\"}}]}")
                .getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/oversized", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, oversized.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(oversized);
            }
        });
        server.start();
        try {
            HttpEndpointHttpClient client = client(500, 1_000, 512);

            TargetExecutionResult result = client.post(
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/oversized",
                    "{}",
                    (body, observation) -> TargetExecutionResult.succeeded("ok", observation));

            assertEquals(TargetFailureCode.PROVIDER_RESPONSE_INVALID, result.failureCode());
            assertEquals(200, result.observation().httpStatus());
            assertNotNull(result.observation().timeToHeadersMs());
            assertNull(result.observation().totalResponseMs());
            assertNull(result.observation().responseBytes());
        } finally {
            server.stop(0);
        }
    }

    private static HttpEndpointHttpClient client(long connectTimeoutMs, long requestTimeoutMs, int maxBytes) {
        HttpEndpointProperties properties = new HttpEndpointProperties(
                connectTimeoutMs, requestTimeoutMs, maxBytes, true, List.of());
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.connectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        return new HttpEndpointHttpClient(httpClient, properties);
    }

    @FunctionalInterface
    private interface SocketBehavior {
        void handle(Socket socket) throws Exception;
    }

    private static Thread startSingleSocketServer(ServerSocket serverSocket, SocketBehavior behavior) {
        Thread thread = new Thread(() -> {
            try (Socket socket = serverSocket.accept()) {
                behavior.handle(socket);
            } catch (Exception ignored) {
            }
        });
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void drainHttpRequestHeaders(Socket socket) throws IOException {
        var input = socket.getInputStream();
        byte[] buffer = new byte[1_024];
        StringBuilder headers = new StringBuilder();
        while (headers.indexOf("\r\n\r\n") < 0) {
            int read = input.read(buffer);
            if (read == -1) {
                break;
            }
            headers.append(new String(buffer, 0, read, StandardCharsets.US_ASCII));
        }
    }
}
