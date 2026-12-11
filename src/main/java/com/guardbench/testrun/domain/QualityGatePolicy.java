package com.guardbench.testrun.domain;

import java.util.Objects;

/**
 * TestRun 생성 시 고정되는 지표별 Quality Gate 정책 스냅샷이다.
 *
 * <p>ADR 0018: 지표마다 판정 반영 여부와 기준값을 정하며 반영하는 지표는 최소 1개다.
 */
public record QualityGatePolicy(
        MetricPolicy assertionPassRate,
        MetricPolicy executionSuccessRate,
        MetricPolicy responseReceiptRate) {

    public static final double DEFAULT_THRESHOLD = 0.95;

    public QualityGatePolicy {
        Objects.requireNonNull(assertionPassRate, "Assertion pass rate policy must not be null");
        Objects.requireNonNull(executionSuccessRate, "Execution success rate policy must not be null");
        Objects.requireNonNull(responseReceiptRate, "Response receipt rate policy must not be null");
        if (!assertionPassRate.gating() && !executionSuccessRate.gating() && !responseReceiptRate.gating()) {
            throw new IllegalArgumentException("Quality Gate policy requires at least one gating metric");
        }
    }

    /** 정책을 생략한 요청에 적용한다. 응답 수신률은 판정에 반영하지 않는다. */
    public static QualityGatePolicy defaultPolicy() {
        return new QualityGatePolicy(
                MetricPolicy.gatedAt(DEFAULT_THRESHOLD),
                MetricPolicy.gatedAt(DEFAULT_THRESHOLD),
                MetricPolicy.notGated());
    }

    /**
     * 단일 지표의 정책이다.
     *
     * @param gating 판정 반영 여부
     * @param threshold 반영하면 0 이상 1 이하의 최소 통과 기준, 반영하지 않으면 null
     */
    public record MetricPolicy(boolean gating, Double threshold) {

        public MetricPolicy {
            if (gating && threshold == null) {
                throw new IllegalArgumentException("Gating metric requires a threshold");
            }
            if (!gating && threshold != null) {
                throw new IllegalArgumentException("Non-gating metric must not have a threshold");
            }
            if (threshold != null && (!Double.isFinite(threshold) || threshold < 0.0 || threshold > 1.0)) {
                throw new IllegalArgumentException("Quality Gate threshold must be between 0 and 1");
            }
        }

        public static MetricPolicy gatedAt(double threshold) {
            return new MetricPolicy(true, threshold);
        }

        public static MetricPolicy notGated() {
            return new MetricPolicy(false, null);
        }
    }
}
