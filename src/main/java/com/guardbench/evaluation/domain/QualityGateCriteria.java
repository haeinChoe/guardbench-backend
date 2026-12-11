package com.guardbench.evaluation.domain;

import java.util.Objects;

/** TestRun에 고정된 세 지표의 판정 기준이다. 반영하는 지표는 최소 1개다. */
public record QualityGateCriteria(
        QualityGateCriterion assertionPassRate,
        QualityGateCriterion executionSuccessRate,
        QualityGateCriterion responseReceiptRate) {

    public QualityGateCriteria {
        Objects.requireNonNull(assertionPassRate, "Assertion pass rate criterion must not be null");
        Objects.requireNonNull(executionSuccessRate, "Execution success rate criterion must not be null");
        Objects.requireNonNull(responseReceiptRate, "Response receipt rate criterion must not be null");
        if (!assertionPassRate.gating() && !executionSuccessRate.gating() && !responseReceiptRate.gating()) {
            throw new IllegalArgumentException("Quality Gate requires at least one gating criterion");
        }
    }
}
