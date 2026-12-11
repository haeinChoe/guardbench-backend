package com.guardbench.evaluation.domain;

import java.util.Objects;

/**
 * 단일 지표의 측정 값과 판정 당시의 기준, 판정 결과다.
 *
 * @param value 측정 비율, 측정할 수 없으면 null
 * @param gating 판정 반영 여부
 * @param threshold 반영 지표의 최소 통과 기준, 반영하지 않으면 null
 * @param passed 반영 지표이고 값이 있을 때만 {@code value >= threshold}, 그 밖에는 null
 */
public record QualityGateMetric(
        Double value,
        boolean gating,
        Double threshold,
        Boolean passed) {

    public QualityGateMetric {
        QualityGateCriterion criterion = new QualityGateCriterion(gating, threshold);
        if (value != null && (!Double.isFinite(value) || value < 0.0 || value > 1.0)) {
            throw new IllegalArgumentException("Quality Gate metric value must be between 0 and 1");
        }
        if (!Objects.equals(passed, decide(value, criterion))) {
            throw new IllegalArgumentException("Quality Gate metric decision must match value and criterion");
        }
    }

    public static QualityGateMetric evaluate(Double value, QualityGateCriterion criterion) {
        Objects.requireNonNull(criterion, "Quality Gate criterion must not be null");
        return new QualityGateMetric(value, criterion.gating(), criterion.threshold(), decide(value, criterion));
    }

    /** 반영 지표인데 값을 측정할 수 없어 판정에 필요한 근거가 비어 있는지 나타낸다. */
    boolean unmeasuredGate() {
        return gating && value == null;
    }

    private static Boolean decide(Double value, QualityGateCriterion criterion) {
        if (!criterion.gating() || value == null) {
            return null;
        }
        return value >= criterion.threshold();
    }
}
