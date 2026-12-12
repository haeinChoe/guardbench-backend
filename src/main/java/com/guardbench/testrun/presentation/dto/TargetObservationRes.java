package com.guardbench.testrun.presentation.dto;

/**
 * Snapshot의 최종 실행 시도에서 관측한 Application Target HTTP 응답 지표다.
 *
 * @see <a href="../../../../../../../../docs/api/openapi.yaml">GuardBench API V1 - TargetObservationRes</a>
 */
public record TargetObservationRes(
        Integer httpStatus,
        Long timeToHeadersMs,
        Long totalResponseMs,
        Long responseBytes,
        Integer attemptCount) {
}
