package com.guardbench.testrun.application.messaging;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Worker가 시작한 뒤 세 queue를 각각 한 번 이상 성공적으로 읽었는지 기록한다.
 *
 * <p>ReceiveMessage 호출이 성공하면 기록한다. 빈 응답도 성공이다.
 * 메시지 처리 결과와는 관계가 없다. 한 번 기록하면 지우지 않으므로,
 * 모두 읽은 뒤에는 이후 읽기가 실패해도 {@link #isReady()}는 계속 true다.
 * 여러 스레드에서 호출해도 안전하다.
 */
public final class WorkerQueueReadiness {

    private final Set<TestRunQueue> readQueues = ConcurrentHashMap.newKeySet();

    public void recordRead(TestRunQueue queue) {
        readQueues.add(queue);
    }

    public boolean isReady() {
        return readQueues.containsAll(Set.of(TestRunQueue.values()));
    }
}
