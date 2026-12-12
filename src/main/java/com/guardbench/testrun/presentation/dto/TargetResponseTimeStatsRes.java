package com.guardbench.testrun.presentation.dto;

/**
 * 본문을 끝까지 받은 Snapshot 표본만으로 nearest-rank 방식으로 계산한 응답 시간 분포다.
 *
 * @see <a href="../../../../../../../../docs/api/openapi.yaml">GuardBench API V1 - TargetResponseTimeStatsRes</a>
 */
public record TargetResponseTimeStatsRes(
        long sampleCount,
        Long p50Ms,
        Long p95Ms,
        Long p99Ms,
        Long maxMs) {
}
