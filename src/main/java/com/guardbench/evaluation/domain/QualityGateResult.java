package com.guardbench.evaluation.domain;

import java.time.Instant;
import java.util.Objects;

/** TestRun의 최종 판정이다. 지표 값은 판정과 관계없이 함께 보존한다. */
public record QualityGateResult(
        TestRunEvaluationReference reference,
        QualityGateStatus status,
        QualityGateMetrics metrics,
        Instant createdAt) {

    public QualityGateResult {
        Objects.requireNonNull(reference, "TestRun evaluation reference must not be null");
        Objects.requireNonNull(status, "Quality Gate status must not be null");
        Objects.requireNonNull(metrics, "Quality Gate metrics must not be null");
        Objects.requireNonNull(createdAt, "Quality Gate createdAt must not be null");
        if (status != metrics.status()) {
            throw new IllegalArgumentException("Quality Gate status must match metric decisions");
        }
    }

    public static QualityGateResult of(
            TestRunEvaluationReference reference,
            QualityGateMetrics metrics,
            Instant createdAt) {
        Objects.requireNonNull(metrics, "Quality Gate metrics must not be null");
        return new QualityGateResult(reference, metrics.status(), metrics, createdAt);
    }

    /** 대상 준비 실패로 아무것도 실행하지 않은 TestRun의 결과다. 모든 지표 값이 비어 있다. */
    public static QualityGateResult notExecuted(
            TestRunEvaluationReference reference,
            QualityGateCriteria criteria,
            Instant createdAt) {
        Objects.requireNonNull(criteria, "Quality Gate criteria must not be null");
        return of(
                reference,
                new QualityGateMetrics(
                        QualityGateMetric.evaluate(null, criteria.assertionPassRate()),
                        QualityGateMetric.evaluate(null, criteria.executionSuccessRate()),
                        QualityGateMetric.evaluate(null, criteria.responseReceiptRate())),
                createdAt);
    }
}
