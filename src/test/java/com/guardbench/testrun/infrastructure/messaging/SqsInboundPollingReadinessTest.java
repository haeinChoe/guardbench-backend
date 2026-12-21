package com.guardbench.testrun.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.guardbench.testrun.application.ExecuteTestRunService;
import com.guardbench.testrun.application.ResolveTestRunService;
import com.guardbench.testrun.application.messaging.TestRunMessageCodec;
import com.guardbench.testrun.application.messaging.TestRunQueue;
import com.guardbench.testrun.application.messaging.WorkerQueueReadiness;
import com.guardbench.testrun.application.port.in.HandleTestExecutionCompletedPort;

import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import tools.jackson.databind.json.JsonMapper;

/** Worker 헬스체크용 queue 읽기 기록은 ReceiveMessage 호출 결과에만 의존한다. */
class SqsInboundPollingReadinessTest {

    private final TestRunMessageCodec codec = new TestRunMessageCodec(JsonMapper.builder().build());
    private final SqsClient sqs = mock(SqsClient.class);
    private final WorkerQueueReadiness readiness = new WorkerQueueReadiness();

    @Test
    @DisplayName("빈 응답도 읽은 것으로 기록한다")
    void emptyResponseCountsAsRead() {
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(ReceiveMessageResponse.builder().messages(java.util.List.<Message>of()).build());

        assertThat(adapter(TestRunQueue.RESOLVE, null).poll()).isZero();

        assertThat(readiness.isReady()).isFalse();
        assertThat(readFor(TestRunQueue.RESOLVE)).isTrue();
    }

    @Test
    @DisplayName("ReceiveMessage가 예외를 던지면 기록하지 않는다")
    void failedReceiveIsNotRecorded() {
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenThrow(new IllegalStateException("sqs down"));

        assertThatThrownBy(() -> adapter(TestRunQueue.FINALIZE, null).poll())
                .isInstanceOf(IllegalStateException.class);

        assertThat(readFor(TestRunQueue.FINALIZE)).isFalse();
    }

    @Test
    @DisplayName("세 queue를 모두 읽은 뒤 ReceiveMessage가 실패해도 준비 상태는 유지된다")
    void failedReceiveAfterAllReadKeepsReady() {
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(ReceiveMessageResponse.builder().messages(java.util.List.<Message>of()).build());
        for (TestRunQueue queue : TestRunQueue.values()) {
            adapter(queue, null).poll();
        }
        assertThat(readiness.isReady()).isTrue();

        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenThrow(new IllegalStateException("sqs down"));
        assertThatThrownBy(() -> adapter(TestRunQueue.RESOLVE, null).poll())
                .isInstanceOf(IllegalStateException.class);

        assertThat(readiness.isReady()).isTrue();
    }

    @Test
    @DisplayName("수신한 메시지가 잘못된 형식이어서 처리되지 않아도 읽은 것으로 기록한다")
    void messageProcessingResultDoesNotMatter() {
        Message malformed = Message.builder().messageId("m-1").receiptHandle("r-1").body("not-json").build();
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(ReceiveMessageResponse.builder().messages(malformed).build());

        adapter(TestRunQueue.FINALIZE, null).poll();

        assertThat(readFor(TestRunQueue.FINALIZE)).isTrue();
    }

    @Test
    @DisplayName("WorkItems는 빈 응답을 받아도 읽은 것으로 기록한다")
    void workItemsEmptyResponseCountsAsRead() {
        WorkItemConcurrencyController controller = new WorkItemConcurrencyController(1, Duration.ofSeconds(1));
        try {
            when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
                    .thenReturn(ReceiveMessageResponse.builder().messages(java.util.List.<Message>of()).build());

            adapter(TestRunQueue.WORK_ITEMS, controller).poll();

            assertThat(readFor(TestRunQueue.WORK_ITEMS)).isTrue();
        } finally {
            controller.close();
        }
    }

    @Test
    @DisplayName("WorkItems ReceiveMessage가 실패하면 기록하지 않는다")
    void workItemsFailedReceiveIsNotRecorded() {
        WorkItemConcurrencyController controller = new WorkItemConcurrencyController(1, Duration.ofSeconds(1));
        try {
            when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenThrow(new IllegalStateException("sqs down"));

            assertThatThrownBy(() -> adapter(TestRunQueue.WORK_ITEMS, controller).poll())
                    .isInstanceOf(IllegalStateException.class);

            assertThat(readFor(TestRunQueue.WORK_ITEMS)).isFalse();
        } finally {
            controller.close();
        }
    }

    @Test
    @DisplayName("WorkItems 빈 slot이 없어 ReceiveMessage를 호출하지 않으면 기록하지 않는다")
    void workItemsWithoutFreeSlotIsNotRecorded() {
        WorkItemConcurrencyController controller = new WorkItemConcurrencyController(1, Duration.ofSeconds(1));
        try {
            controller.reserveAvailableSlots(1);

            adapter(TestRunQueue.WORK_ITEMS, controller).poll();

            assertThat(readFor(TestRunQueue.WORK_ITEMS)).isFalse();
        } finally {
            controller.close();
        }
    }

    /** 나머지 queue를 기록한 뒤 준비 여부를 보면, 해당 queue가 기록됐는지와 같다. */
    private boolean readFor(TestRunQueue queue) {
        for (TestRunQueue other : TestRunQueue.values()) {
            if (other != queue) {
                readiness.recordRead(other);
            }
        }
        return readiness.isReady();
    }

    private SqsInboundPollingAdapter adapter(TestRunQueue queue, WorkItemConcurrencyController controller) {
        return new SqsInboundPollingAdapter(sqs, codec, "https://sqs.example/" + queue.queueName(), queue,
                new SqsProperties.Polling(10, 0, 90),
                mock(ResolveTestRunService.class), mock(ExecuteTestRunService.class),
                mock(HandleTestExecutionCompletedPort.class), controller, readiness);
    }
}
