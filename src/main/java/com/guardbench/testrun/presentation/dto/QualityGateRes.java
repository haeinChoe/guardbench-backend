package com.guardbench.testrun.presentation.dto;

/**
 * {@code metrics}는 판정 상태와 관계없이 항상 세 지표를 모두 담는다.
 *
 * @see <a href="../../../../../../../../docs/api/openapi.yaml">GuardBench API V1 - QualityGateRes</a>
 */
public record QualityGateRes(String status, QualityGateMetricsRes metrics) {
}
