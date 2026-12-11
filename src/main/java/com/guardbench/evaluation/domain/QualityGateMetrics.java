package com.guardbench.evaluation.domain;

import java.util.List;
import java.util.Objects;

public record QualityGateMetrics(
        QualityGateMetric assertionPassRate,
        QualityGateMetric executionSuccessRate,
        QualityGateMetric responseReceiptRate) {

    public QualityGateMetrics {
        Objects.requireNonNull(assertionPassRate, "Assertion pass rate metric must not be null");
        Objects.requireNonNull(executionSuccessRate, "Execution success rate metric must not be null");
        Objects.requireNonNull(responseReceiptRate, "Response receipt rate metric must not be null");
        if (!assertionPassRate.gating() && !executionSuccessRate.gating() && !responseReceiptRate.gating()) {
            throw new IllegalArgumentException("Quality Gate requires at least one gating metric");
        }
    }

    /**
     * ADR 0018 판정 규칙이다. 기준 미달인 반영 지표가 있으면 FAIL, 그렇지 않고 값을 측정할 수 없는
     * 반영 지표가 있으면 NOT_EVALUATED, 그 밖에는 PASS다. 반영하지 않는 지표는 판정에 쓰지 않는다.
     */
    public QualityGateStatus status() {
        List<QualityGateMetric> metrics = List.of(assertionPassRate, executionSuccessRate, responseReceiptRate);
        if (metrics.stream().anyMatch(metric -> Boolean.FALSE.equals(metric.passed()))) {
            return QualityGateStatus.FAIL;
        }
        if (metrics.stream().anyMatch(QualityGateMetric::unmeasuredGate)) {
            return QualityGateStatus.NOT_EVALUATED;
        }
        return QualityGateStatus.PASS;
    }
}
