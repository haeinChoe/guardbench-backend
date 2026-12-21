package com.guardbench.testrun.presentation.controller;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.guardbench.testrun.application.messaging.WorkerQueueReadiness;

/**
 * Worker가 세 queue를 모두 읽었는지 알려 주는 배포용 endpoint다.
 *
 * <p>Worker가 시작한 뒤 세 queue를 각각 한 번 이상 읽었으면 200, 아니면 503을 돌려준다.
 * 한 번 200이 되면 다시 503이 되지 않는다. 본문은 {@code /health}처럼 비어 있다.
 * {@code guardbench.worker.enabled=true}일 때만 등록된다.
 */
@RestController
@ConditionalOnProperty(name = "guardbench.worker.enabled", havingValue = "true")
public class WorkerHealthController {

    private final WorkerQueueReadiness readiness;

    WorkerHealthController(WorkerQueueReadiness readiness) {
        this.readiness = readiness;
    }

    @GetMapping("/health/worker")
    public ResponseEntity<Void> workerHealth() {
        return readiness.isReady()
                ? ResponseEntity.ok().build()
                : ResponseEntity.status(503).build();
    }
}
