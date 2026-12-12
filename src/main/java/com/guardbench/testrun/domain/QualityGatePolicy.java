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
    private static final boolean ASSERTION_PASS_RATE_DEFAULT_GATING = true;
    private static final boolean EXECUTION_SUCCESS_RATE_DEFAULT_GATING = true;
    private static final boolean RESPONSE_RECEIPT_RATE_DEFAULT_GATING = false;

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
        return resolve(null, null, null);
    }

    /**
     * 부분 입력된 지표별 정책에서 생략한 값만 지표별 기본값으로 채우고 정책 불변식을 검증한다.
     */
    public static QualityGatePolicy resolve(
            MetricPolicyInput assertionPassRate,
            MetricPolicyInput executionSuccessRate,
            MetricPolicyInput responseReceiptRate) {
        return new QualityGatePolicy(
                resolveMetric(assertionPassRate, ASSERTION_PASS_RATE_DEFAULT_GATING),
                resolveMetric(executionSuccessRate, EXECUTION_SUCCESS_RATE_DEFAULT_GATING),
                resolveMetric(responseReceiptRate, RESPONSE_RECEIPT_RATE_DEFAULT_GATING));
    }

    private static MetricPolicy resolveMetric(MetricPolicyInput input, boolean defaultGating) {
        boolean gating = input != null && input.gating() != null ? input.gating() : defaultGating;
        Double threshold = input == null ? null : input.threshold();
        if (!gating) {
            if (threshold != null) {
                throw new IllegalArgumentException("Non-gating metric must not have a threshold");
            }
            return MetricPolicy.notGated();
        }
        return MetricPolicy.gatedAt(threshold != null ? threshold : DEFAULT_THRESHOLD);
    }

    /**
     * 생략 가능한 단일 지표 정책 입력이다. {@code null} 필드는 해당 지표의 기본값으로 해석한다.
     */
    public record MetricPolicyInput(Boolean gating, Double threshold) {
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
