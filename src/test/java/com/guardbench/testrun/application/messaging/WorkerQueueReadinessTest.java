package com.guardbench.testrun.application.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WorkerQueueReadinessTest {

    @Test
    @DisplayName("아무 queue도 읽지 않았으면 준비되지 않았다")
    void notReadyAtStart() {
        assertThat(new WorkerQueueReadiness().isReady()).isFalse();
    }

    @Test
    @DisplayName("세 queue 중 하나라도 읽지 않았으면 준비되지 않았다")
    void notReadyWhenAnyQueueIsMissing() {
        for (TestRunQueue missing : TestRunQueue.values()) {
            WorkerQueueReadiness readiness = new WorkerQueueReadiness();
            for (TestRunQueue queue : TestRunQueue.values()) {
                if (queue != missing) {
                    readiness.recordRead(queue);
                }
            }
            assertThat(readiness.isReady()).as("missing=%s", missing).isFalse();
        }
    }

    @Test
    @DisplayName("같은 queue를 여러 번 읽어도 다른 queue를 대신하지 않는다")
    void repeatedReadsOfOneQueueDoNotCountForOthers() {
        WorkerQueueReadiness readiness = new WorkerQueueReadiness();
        readiness.recordRead(TestRunQueue.RESOLVE);
        readiness.recordRead(TestRunQueue.RESOLVE);
        readiness.recordRead(TestRunQueue.RESOLVE);

        assertThat(readiness.isReady()).isFalse();
    }

    @Test
    @DisplayName("세 queue를 모두 읽으면 준비되었다")
    void readyWhenAllQueuesAreRead() {
        WorkerQueueReadiness readiness = new WorkerQueueReadiness();
        for (TestRunQueue queue : TestRunQueue.values()) {
            readiness.recordRead(queue);
        }

        assertThat(readiness.isReady()).isTrue();
    }

    @Test
    @DisplayName("여러 스레드에서 동시에 기록해도 세 queue가 모두 반영된다")
    void concurrentRecordsAreAllVisible() throws Exception {
        WorkerQueueReadiness readiness = new WorkerQueueReadiness();
        ExecutorService executor = Executors.newFixedThreadPool(6);
        try {
            CountDownLatch start = new CountDownLatch(1);
            for (int i = 0; i < 6; i++) {
                TestRunQueue queue = TestRunQueue.values()[i % TestRunQueue.values().length];
                executor.submit(() -> {
                    start.await();
                    readiness.recordRead(queue);
                    return null;
                });
            }
            start.countDown();
            executor.shutdown();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        assertThat(readiness.isReady()).isTrue();
    }
}
