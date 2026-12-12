package com.guardbench.target.infrastructure.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.guardbench.testrun.application.port.out.TargetExecutionResult;
import com.guardbench.testrun.application.port.out.TargetFailureCode;
import com.guardbench.testrun.application.port.out.TargetObservation;

/** OpenAI-compatible HTTP Application Target과 통신하며 전체 측정 한도와 관측 값을 수집한다. */
final class HttpEndpointHttpClient {

    private static final String JSON_CONTENT_TYPE = "application/json";
    private static final byte[] EMPTY_BYTES = new byte[0];

    private final HttpClient httpClient;
    private final HttpEndpointProperties properties;

    HttpEndpointHttpClient(HttpClient httpClient, HttpEndpointProperties properties) {
        this.httpClient = Objects.requireNonNull(httpClient);
        this.properties = Objects.requireNonNull(properties);
    }

    TargetExecutionResult post(String endpointUrl, String requestBody, ResponseParser responseParser) {
        final URI endpoint;
        try {
            endpoint = HttpEndpointUrlValidator.parse(endpointUrl);
            HttpEndpointUrlValidator.validateResolvedAddress(
                    endpoint,
                    properties.allowPrivateAddresses(),
                    properties.allowedPrivateHostnames());
        } catch (UnknownHostException | IllegalArgumentException exception) {
            return TargetExecutionResult.failed(
                    TargetFailureCode.TARGET_CONFIGURATION_INVALID, TargetObservation.empty());
        }

        Duration totalTimeout = Duration.ofMillis(properties.requestTimeoutMs());
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(totalTimeout)
                .header("Content-Type", JSON_CONTENT_TYPE)
                .header("Accept", JSON_CONTENT_TYPE)
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        long startedNanos = System.nanoTime();
        long deadlineNanos = startedNanos + totalTimeout.toNanos();
        ResponseProgress progress = new ResponseProgress(startedNanos);

        CompletableFuture<HttpResponse<BodyReadResult>> future = httpClient.sendAsync(
                request,
                responseInfo -> {
                    progress.recordHeaders(responseInfo.statusCode(), System.nanoTime());
                    boolean captureBody = responseInfo.statusCode() >= 200
                            && responseInfo.statusCode() < 300
                            && isJson(responseInfo.headers());
                    return new BoundedBodySubscriber(properties.maxResponseBytes(), captureBody, progress);
                });

        try {
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0L) {
                cancelRequest(future, progress);
                return TargetExecutionResult.failed(
                        TargetFailureCode.PROVIDER_TIMEOUT, progress.headersOnlyObservation());
            }

            HttpResponse<BodyReadResult> response = future.get(remainingNanos, TimeUnit.NANOSECONDS);
            BodyReadResult bodyResult = response.body();
            TargetObservation observation = progress.toObservation(bodyResult);

            TargetFailureCode statusFailure = statusFailureCode(response.statusCode());
            if (statusFailure != null) {
                return TargetExecutionResult.failed(statusFailure, observation);
            }
            if (!isJson(response.headers())) {
                return TargetExecutionResult.failed(TargetFailureCode.PROVIDER_RESPONSE_INVALID, observation);
            }
            if (bodyResult.sizeExceeded() || bodyResult.body().length == 0) {
                return TargetExecutionResult.failed(TargetFailureCode.PROVIDER_RESPONSE_INVALID, observation);
            }
            return responseParser.parse(bodyResult.body(), observation);
        } catch (TimeoutException exception) {
            cancelRequest(future, progress);
            return TargetExecutionResult.failed(
                    TargetFailureCode.PROVIDER_TIMEOUT, progress.headersOnlyObservation());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            cancelRequest(future, progress);
            return TargetExecutionResult.failed(
                    TargetFailureCode.PROVIDER_TIMEOUT, progress.headersOnlyObservation());
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof HttpTimeoutException) {
                return TargetExecutionResult.failed(
                        TargetFailureCode.PROVIDER_TIMEOUT, progress.headersOnlyObservation());
            }
            return TargetExecutionResult.failed(
                    TargetFailureCode.PROVIDER_UNAVAILABLE, progress.headersOnlyObservation());
        }
    }

    private static void cancelRequest(
            CompletableFuture<HttpResponse<BodyReadResult>> future,
            ResponseProgress progress
    ) {
        progress.cancelSubscription();
        future.cancel(true);
    }

    private static TargetFailureCode statusFailureCode(int statusCode) {
        if (statusCode == 404) return TargetFailureCode.TARGET_NOT_FOUND;
        if (statusCode == 401 || statusCode == 403) return TargetFailureCode.TARGET_ACCESS_DENIED;
        if (statusCode >= 400 && statusCode < 500) return TargetFailureCode.TARGET_CONFIGURATION_INVALID;
        if (statusCode >= 500) return TargetFailureCode.PROVIDER_UNAVAILABLE;
        if (statusCode < 200 || statusCode >= 300) return TargetFailureCode.PROVIDER_RESPONSE_INVALID;
        return null;
    }

    private static boolean isJson(java.net.http.HttpHeaders headers) {
        return headers.firstValue("Content-Type")
                .map(value -> value.toLowerCase(Locale.ROOT).startsWith(JSON_CONTENT_TYPE))
                .orElse(false);
    }

    private static long elapsedMillis(long startedNanos, long endedNanos) {
        return Math.max(0L, (endedNanos - startedNanos) / 1_000_000L);
    }

    @FunctionalInterface
    interface ResponseParser {
        TargetExecutionResult parse(byte[] body, TargetObservation observation);
    }

    private record HeadersSnapshot(int httpStatus, long timeToHeadersMs) {
    }

    private record BodyReadResult(byte[] body, long totalBytes, Long totalResponseMs, boolean sizeExceeded) {
        private static BodyReadResult completed(byte[] body, long totalBytes, long totalResponseMs) {
            return new BodyReadResult(body, totalBytes, totalResponseMs, false);
        }

        private static BodyReadResult sizeExceededResult() {
            return new BodyReadResult(EMPTY_BYTES, 0L, null, true);
        }
    }

    private static final class ResponseProgress {
        private final long startedNanos;
        private final AtomicReference<HeadersSnapshot> headers = new AtomicReference<>();
        private final AtomicReference<Flow.Subscription> subscription = new AtomicReference<>();
        private final AtomicBoolean cancelled = new AtomicBoolean(false);

        private ResponseProgress(long startedNanos) {
            this.startedNanos = startedNanos;
        }

        private void recordHeaders(int httpStatus, long headersNanos) {
            headers.compareAndSet(null, new HeadersSnapshot(httpStatus, elapsedMillis(startedNanos, headersNanos)));
        }

        private HeadersSnapshot headersSnapshot() {
            return headers.get();
        }

        private TargetObservation headersOnlyObservation() {
            HeadersSnapshot snapshot = headers.get();
            if (snapshot == null) {
                return TargetObservation.empty();
            }
            return TargetObservation.headersOnly(snapshot.httpStatus(), snapshot.timeToHeadersMs());
        }

        private TargetObservation toObservation(BodyReadResult bodyResult) {
            HeadersSnapshot snapshot = headers.get();
            if (snapshot == null) {
                return TargetObservation.empty();
            }
            if (bodyResult.sizeExceeded() || bodyResult.totalResponseMs() == null) {
                return TargetObservation.headersOnly(snapshot.httpStatus(), snapshot.timeToHeadersMs());
            }
            long totalResponseMs = Math.max(snapshot.timeToHeadersMs(), bodyResult.totalResponseMs());
            return TargetObservation.completed(
                    snapshot.httpStatus(), snapshot.timeToHeadersMs(), totalResponseMs, bodyResult.totalBytes());
        }

        private boolean registerSubscription(Flow.Subscription sub) {
            if (!subscription.compareAndSet(null, sub)) {
                return false;
            }
            return !cancelled.get();
        }

        private boolean isCancelled() {
            return cancelled.get();
        }

        private void cancelSubscription() {
            cancelled.set(true);
            Flow.Subscription sub = subscription.get();
            if (sub != null) {
                sub.cancel();
            }
        }
    }

    private static final class BoundedBodySubscriber implements HttpResponse.BodySubscriber<BodyReadResult> {
        private final int maxResponseBytes;
        private final boolean captureBody;
        private final ResponseProgress progress;
        private final CompletableFuture<BodyReadResult> bodyFuture = new CompletableFuture<>();
        private final ByteArrayOutputStream output;
        private Flow.Subscription subscription;
        private long totalBytes;
        private boolean finished;

        private BoundedBodySubscriber(
                int maxResponseBytes,
                boolean captureBody,
                ResponseProgress progress
        ) {
            this.maxResponseBytes = maxResponseBytes;
            this.captureBody = captureBody;
            this.progress = progress;
            this.output = captureBody ? new ByteArrayOutputStream() : null;
        }

        @Override
        public CompletionStage<BodyReadResult> getBody() {
            return bodyFuture;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            if (!progress.registerSubscription(subscription)) {
                subscription.cancel();
                return;
            }
            subscription.request(1);
        }

        @Override
        public void onNext(List<ByteBuffer> items) {
            if (finished || progress.isCancelled()) {
                return;
            }
            for (ByteBuffer item : items) {
                int remaining = item.remaining();
                if (totalBytes + remaining > maxResponseBytes) {
                    finished = true;
                    progress.cancelSubscription();
                    bodyFuture.complete(BodyReadResult.sizeExceededResult());
                    return;
                }
                if (captureBody && remaining > 0) {
                    byte[] chunk = new byte[remaining];
                    item.get(chunk);
                    output.write(chunk, 0, chunk.length);
                } else {
                    item.position(item.position() + remaining);
                }
                totalBytes += remaining;
            }
            subscription.request(1);
        }

        @Override
        public void onError(Throwable throwable) {
            if (!finished) {
                finished = true;
                bodyFuture.completeExceptionally(throwable);
            }
        }

        @Override
        public void onComplete() {
            if (finished || progress.isCancelled()) {
                return;
            }
            finished = true;
            long completedNanos = System.nanoTime();
            HeadersSnapshot snapshot = progress.headersSnapshot();
            long elapsed = elapsedMillis(progress.startedNanos, completedNanos);
            long totalResponseMs = snapshot == null ? elapsed : Math.max(snapshot.timeToHeadersMs(), elapsed);
            byte[] bytes = captureBody ? output.toByteArray() : EMPTY_BYTES;
            bodyFuture.complete(BodyReadResult.completed(bytes, totalBytes, totalResponseMs));
        }
    }
}
