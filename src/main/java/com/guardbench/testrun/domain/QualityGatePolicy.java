package com.guardbench.testrun.domain;

import java.util.ArrayList;
import java.util.List;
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
     * 부분 입력된 지표별 정책에서 생략한 값만 지표별 기본값으로 채워 해석할 때 위반하는 모든 규칙을 반환한다.
     */
    public static List<PolicyViolation> validate(
            MetricPolicyInput assertionPassRate,
            MetricPolicyInput executionSuccessRate,
            MetricPolicyInput responseReceiptRate) {
        List<PolicyViolation> violations = new ArrayList<>();
        boolean assertionGating = validateMetric(
                Metric.ASSERTION_PASS_RATE, assertionPassRate, ASSERTION_PASS_RATE_DEFAULT_GATING, violations);
        boolean executionGating = validateMetric(
                Metric.EXECUTION_SUCCESS_RATE, executionSuccessRate, EXECUTION_SUCCESS_RATE_DEFAULT_GATING, violations);
        boolean responseReceiptGating = validateMetric(
                Metric.RESPONSE_RECEIPT_RATE, responseReceiptRate, RESPONSE_RECEIPT_RATE_DEFAULT_GATING, violations);
        if (!assertionGating && !executionGating && !responseReceiptGating) {
            violations.add(NoGatingMetricViolation.INSTANCE);
        }
        return List.copyOf(violations);
    }

    /**
     * 부분 입력된 지표별 정책에서 생략한 값만 지표별 기본값으로 채우고 정책 불변식을 검증한다.
     */
    public static QualityGatePolicy resolve(
            MetricPolicyInput assertionPassRate,
            MetricPolicyInput executionSuccessRate,
            MetricPolicyInput responseReceiptRate) {
        List<PolicyViolation> violations = validate(assertionPassRate, executionSuccessRate, responseReceiptRate);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violationMessage(violations.getFirst()));
        }
        return new QualityGatePolicy(
                resolveMetric(assertionPassRate, ASSERTION_PASS_RATE_DEFAULT_GATING),
                resolveMetric(executionSuccessRate, EXECUTION_SUCCESS_RATE_DEFAULT_GATING),
                resolveMetric(responseReceiptRate, RESPONSE_RECEIPT_RATE_DEFAULT_GATING));
    }

    private static boolean validateMetric(
            Metric metric,
            MetricPolicyInput input,
            boolean defaultGating,
            List<PolicyViolation> violations) {
        boolean gating = resolveGating(input, defaultGating);
        Double threshold = input == null ? null : input.threshold();
        if (!gating) {
            if (threshold != null) {
                violations.add(new MetricViolation(metric, MetricViolationReason.THRESHOLD_FOR_NON_GATING_METRIC));
            }
            return false;
        }
        if (threshold != null && !isValidThreshold(threshold)) {
            violations.add(new MetricViolation(metric, MetricViolationReason.THRESHOLD_OUT_OF_RANGE));
        }
        return true;
    }

    private static MetricPolicy resolveMetric(MetricPolicyInput input, boolean defaultGating) {
        boolean gating = resolveGating(input, defaultGating);
        Double threshold = input == null ? null : input.threshold();
        if (!gating) {
            return MetricPolicy.notGated();
        }
        return MetricPolicy.gatedAt(threshold != null ? threshold : DEFAULT_THRESHOLD);
    }

    private static boolean resolveGating(MetricPolicyInput input, boolean defaultGating) {
        return input != null && input.gating() != null ? input.gating() : defaultGating;
    }

    private static boolean isValidThreshold(double threshold) {
        return Double.isFinite(threshold) && threshold >= 0.0 && threshold <= 1.0;
    }

    private static String violationMessage(PolicyViolation violation) {
        return switch (violation) {
            case MetricViolation metricViolation -> switch (metricViolation.reason()) {
                case THRESHOLD_FOR_NON_GATING_METRIC -> "Non-gating metric must not have a threshold";
                case THRESHOLD_OUT_OF_RANGE -> "Quality Gate threshold must be between 0 and 1";
            };
            case NoGatingMetricViolation ignored -> "Quality Gate policy requires at least one gating metric";
        };
    }

    /** Quality Gate 정책에 포함되는 지표 식별자다. */
    public enum Metric {
        ASSERTION_PASS_RATE,
        EXECUTION_SUCCESS_RATE,
        RESPONSE_RECEIPT_RATE
    }

    /** 단일 지표 정책 입력의 규칙 위반 원인이다. */
    public enum MetricViolationReason {
        THRESHOLD_FOR_NON_GATING_METRIC,
        THRESHOLD_OUT_OF_RANGE
    }

    /** 부분 입력된 Quality Gate 정책 해석 시 발견된 규칙 위반이다. */
    public sealed interface PolicyViolation permits MetricViolation, NoGatingMetricViolation {
    }

    /** 특정 지표의 threshold 규칙 위반이다. */
    public record MetricViolation(Metric metric, MetricViolationReason reason) implements PolicyViolation {
        public MetricViolation {
            Objects.requireNonNull(metric, "metric must not be null");
            Objects.requireNonNull(reason, "reason must not be null");
        }
    }

    /** 기본값 해석 후 판정에 반영하는 지표가 하나도 없는 위반이다. */
    public record NoGatingMetricViolation() implements PolicyViolation {
        public static final NoGatingMetricViolation INSTANCE = new NoGatingMetricViolation();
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
            if (threshold != null && !isValidThreshold(threshold)) {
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
