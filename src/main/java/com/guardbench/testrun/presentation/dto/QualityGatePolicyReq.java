package com.guardbench.testrun.presentation.dto;

import java.util.List;

import com.guardbench.testrun.domain.QualityGatePolicy;
import com.guardbench.testrun.presentation.validation.ValidQualityGatePolicy;

/** 세 지표와 각 필드를 생략할 수 있는 Quality Gate 정책 요청이다. */
@ValidQualityGatePolicy
public record QualityGatePolicyReq(
        QualityGateMetricPolicyReq assertionPassRate,
        QualityGateMetricPolicyReq executionSuccessRate,
        QualityGateMetricPolicyReq responseReceiptRate) {

    public List<QualityGatePolicy.PolicyViolation> validate() {
        return QualityGatePolicy.validate(
                toInput(assertionPassRate),
                toInput(executionSuccessRate),
                toInput(responseReceiptRate));
    }

    public QualityGatePolicy toDomain() {
        return QualityGatePolicy.resolve(
                toInput(assertionPassRate),
                toInput(executionSuccessRate),
                toInput(responseReceiptRate));
    }

    private static QualityGatePolicy.MetricPolicyInput toInput(QualityGateMetricPolicyReq metric) {
        return metric == null ? null : metric.toInput();
    }
}
