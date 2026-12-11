package com.guardbench.testrun.presentation.dto;

/**
 * 단일 지표의 값, 판정 반영 여부, 기준과 통과 여부다. 측정할 수 없으면 {@code value}가, 반영하지 않으면
 * {@code threshold}가 {@code null}이고 {@code passed}는 반영 지표이며 값이 있을 때만 존재한다.
 */
public record QualityGateMetricRes(
        Double value,
        boolean gating,
        Double threshold,
        Boolean passed) {
}
