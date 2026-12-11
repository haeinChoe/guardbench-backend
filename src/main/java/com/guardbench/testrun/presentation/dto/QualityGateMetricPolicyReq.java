package com.guardbench.testrun.presentation.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import com.guardbench.testrun.domain.QualityGatePolicy;

/** 단일 지표의 판정 반영 여부와 기준값이다. {@code threshold}는 반영할 때만 보낸다. */
public record QualityGateMetricPolicyReq(
        @NotNull(message = "gating은 필수입니다.")
        Boolean gating,
        @DecimalMin(value = "0.0", message = "threshold는 0 이상이어야 합니다.")
        @DecimalMax(value = "1.0", message = "threshold는 1 이하여야 합니다.")
        Double threshold) {

    @AssertTrue(message = "gating이 true이면 threshold가 필수이고, false이면 threshold를 보낼 수 없습니다.")
    private boolean isThresholdConsistent() {
        return gating == null || gating == (threshold != null);
    }

    QualityGatePolicy.MetricPolicy toDomain() {
        return new QualityGatePolicy.MetricPolicy(gating, threshold);
    }
}
