package com.guardbench.testrun.presentation.dto;

import java.util.List;

/**
 * TestRun의 저장된 Target 관측 값 요약이다. Quality Gate 판정과 별도다.
 *
 * @see <a href="../../../../../../../../docs/api/openapi.yaml">GuardBench API V1 - TargetObservationSummaryRes</a>
 */
public record TargetObservationSummaryRes(
        TargetResponseTimeStatsRes responseTimeMs,
        long timeoutCount,
        List<TargetHttpStatusCountRes> httpStatusCounts,
        long noHeaderCount) {
}
