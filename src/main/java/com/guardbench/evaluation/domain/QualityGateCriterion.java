package com.guardbench.evaluation.domain;

/**
 * 단일 지표에 적용할 판정 기준이다.
 *
 * @param gating 판정 반영 여부
 * @param threshold 반영하면 0 이상 1 이하의 최소 통과 기준, 반영하지 않으면 null
 */
public record QualityGateCriterion(boolean gating, Double threshold) {

    public QualityGateCriterion {
        if (gating && threshold == null) {
            throw new IllegalArgumentException("Gating Quality Gate criterion requires a threshold");
        }
        if (!gating && threshold != null) {
            throw new IllegalArgumentException("Non-gating Quality Gate criterion must not have a threshold");
        }
        if (threshold != null && (!Double.isFinite(threshold) || threshold < 0.0 || threshold > 1.0)) {
            throw new IllegalArgumentException("Quality Gate threshold must be between 0 and 1");
        }
    }
}
