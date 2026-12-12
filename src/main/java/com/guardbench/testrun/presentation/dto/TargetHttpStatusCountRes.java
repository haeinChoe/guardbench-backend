package com.guardbench.testrun.presentation.dto;

/**
 * HTTP 상태 코드별 관측 건수다.
 *
 * @see <a href="../../../../../../../../docs/api/openapi.yaml">GuardBench API V1 - TargetHttpStatusCountRes</a>
 */
public record TargetHttpStatusCountRes(
        int httpStatus,
        long count) {
}
