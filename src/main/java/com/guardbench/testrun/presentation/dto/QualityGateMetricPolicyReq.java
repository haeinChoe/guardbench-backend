package com.guardbench.testrun.presentation.dto;

import com.guardbench.testrun.domain.QualityGatePolicy;

/** 단일 지표의 생략 가능한 판정 반영 여부와 기준값이다. {@code threshold}는 반영할 때만 보낸다. */
public record QualityGateMetricPolicyReq(
        Boolean gating,
        Double threshold) {

    QualityGatePolicy.MetricPolicyInput toInput() {
        return new QualityGatePolicy.MetricPolicyInput(gating, threshold);
    }
}
