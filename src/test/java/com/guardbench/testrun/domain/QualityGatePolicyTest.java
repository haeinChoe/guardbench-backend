package com.guardbench.testrun.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.guardbench.testrun.domain.QualityGatePolicy.Metric;
import com.guardbench.testrun.domain.QualityGatePolicy.MetricPolicy;
import com.guardbench.testrun.domain.QualityGatePolicy.MetricPolicyInput;
import com.guardbench.testrun.domain.QualityGatePolicy.MetricViolation;
import com.guardbench.testrun.domain.QualityGatePolicy.MetricViolationReason;
import com.guardbench.testrun.domain.QualityGatePolicy.NoGatingMetricViolation;
import com.guardbench.testrun.domain.QualityGatePolicy.PolicyViolation;

class QualityGatePolicyTest {

    @Test
    @DisplayName("기본 정책은 Assertion·실행 성공률을 0.95로 반영하고 응답 수신율은 반영하지 않는다")
    void defaultPolicyGatesAssertionAndExecution() {
        QualityGatePolicy policy = QualityGatePolicy.defaultPolicy();

        assertEquals(MetricPolicy.gatedAt(0.95), policy.assertionPassRate());
        assertEquals(MetricPolicy.gatedAt(0.95), policy.executionSuccessRate());
        assertEquals(MetricPolicy.notGated(), policy.responseReceiptRate());
    }

    @Test
    @DisplayName("모든 지표가 비어 있거나 필드가 모두 생략되면 기본 정책과 같게 해석한다")
    void resolvesEmptyInputsToDefaultPolicy() {
        assertEquals(QualityGatePolicy.defaultPolicy(), QualityGatePolicy.resolve(null, null, null));
        assertEquals(
                QualityGatePolicy.defaultPolicy(),
                QualityGatePolicy.resolve(
                        new MetricPolicyInput(null, null),
                        new MetricPolicyInput(null, null),
                        new MetricPolicyInput(null, null)));
    }

    @Test
    @DisplayName("일부 지표와 필드만 입력하면 생략한 값만 지표별 기본값으로 채운다")
    void resolvesPartialInputsWithMetricDefaults() {
        QualityGatePolicy policy = QualityGatePolicy.resolve(
                null,
                new MetricPolicyInput(null, 0.9),
                new MetricPolicyInput(true, null));

        assertEquals(MetricPolicy.gatedAt(0.95), policy.assertionPassRate());
        assertEquals(MetricPolicy.gatedAt(0.9), policy.executionSuccessRate());
        assertEquals(MetricPolicy.gatedAt(0.95), policy.responseReceiptRate());
    }

    @Test
    @DisplayName("기대 일치율과 실행 성공률은 threshold만 보내도 기본 반영 여부(true)로 해석한다")
    void resolvesThresholdOnlyForDefaultGatedMetrics() {
        QualityGatePolicy policy = QualityGatePolicy.resolve(
                new MetricPolicyInput(null, 0.85),
                new MetricPolicyInput(null, 0.8),
                null);

        assertEquals(MetricPolicy.gatedAt(0.85), policy.assertionPassRate());
        assertEquals(MetricPolicy.gatedAt(0.8), policy.executionSuccessRate());
        assertEquals(MetricPolicy.notGated(), policy.responseReceiptRate());
    }

    @Test
    @DisplayName("응답 수신률은 gating 없이 threshold만 보내면 기본이 비반영이므로 거부한다")
    void rejectsThresholdOnlyForResponseReceiptRate() {
        assertThrows(IllegalArgumentException.class, () -> QualityGatePolicy.resolve(
                null, null, new MetricPolicyInput(null, 0.9)));
    }

    @Test
    @DisplayName("비반영 지표에 threshold를 보내면 거부한다")
    void rejectsThresholdForExplicitNonGatingMetric() {
        assertThrows(IllegalArgumentException.class, () -> QualityGatePolicy.resolve(
                new MetricPolicyInput(false, 0.9), null, null));
        assertThrows(IllegalArgumentException.class, () -> QualityGatePolicy.resolve(
                null, new MetricPolicyInput(false, -0.01), null));
    }

    @Test
    @DisplayName("기본값을 채운 결과 반영 지표가 0개면 거부한다")
    void rejectsResolvedPolicyWithoutGatingMetric() {
        assertThrows(IllegalArgumentException.class, () -> QualityGatePolicy.resolve(
                new MetricPolicyInput(false, null),
                new MetricPolicyInput(false, null),
                null));
    }

    @Test
    @DisplayName("응답 수신률만 반영으로 켜고 나머지를 꺼도 유효한 정책으로 해석한다")
    void resolvesWhenOnlyResponseReceiptRateIsGated() {
        QualityGatePolicy policy = QualityGatePolicy.resolve(
                new MetricPolicyInput(false, null),
                new MetricPolicyInput(false, null),
                new MetricPolicyInput(true, null));

        assertEquals(MetricPolicy.notGated(), policy.assertionPassRate());
        assertEquals(MetricPolicy.notGated(), policy.executionSuccessRate());
        assertEquals(MetricPolicy.gatedAt(0.95), policy.responseReceiptRate());
    }

    @Test
    @DisplayName("반영 지표가 하나도 없는 정책은 거부한다")
    void rejectsPolicyWithoutGatingMetric() {
        assertThrows(IllegalArgumentException.class, () -> new QualityGatePolicy(
                MetricPolicy.notGated(), MetricPolicy.notGated(), MetricPolicy.notGated()));
    }

    @Test
    @DisplayName("반영 지표에 기준값이 없거나 반영하지 않는 지표에 기준값이 있으면 거부한다")
    void rejectsInconsistentThreshold() {
        assertThrows(IllegalArgumentException.class, () -> new MetricPolicy(true, null));
        assertThrows(IllegalArgumentException.class, () -> new MetricPolicy(false, 0.9));
    }

    @ParameterizedTest
    @ValueSource(doubles = {-0.01, 1.01, Double.NaN, Double.POSITIVE_INFINITY})
    @DisplayName("0과 1 범위를 벗어난 기준값은 거부한다")
    void rejectsOutOfRangeThreshold(double threshold) {
        assertThrows(IllegalArgumentException.class, () -> MetricPolicy.gatedAt(threshold));
        assertThrows(IllegalArgumentException.class, () -> QualityGatePolicy.resolve(
                new MetricPolicyInput(true, threshold), null, null));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, 1.0})
    @DisplayName("경계값 0과 1은 기준값으로 허용한다")
    void acceptsBoundaryThreshold(double threshold) {
        assertEquals(threshold, MetricPolicy.gatedAt(threshold).threshold());
    }

    @Test
    @DisplayName("유효한 부분 정책 입력은 위반 목록이 비어 있다")
    void validateReturnsEmptyListForValidPolicyInputs() {
        List<PolicyViolation> violations = QualityGatePolicy.validate(
                null,
                new MetricPolicyInput(null, 0.9),
                new MetricPolicyInput(true, null));

        assertTrue(violations.isEmpty());
    }

    @Test
    @DisplayName("여러 지표가 규칙을 어기면 모든 위반을 함께 반환한다")
    void validateCollectsAllMetricAndPolicyViolations() {
        List<PolicyViolation> twoRangeViolations = QualityGatePolicy.validate(
                new MetricPolicyInput(true, -0.01),
                new MetricPolicyInput(null, 1.01),
                null);

        assertEquals(
                List.of(
                        new MetricViolation(Metric.ASSERTION_PASS_RATE, MetricViolationReason.THRESHOLD_OUT_OF_RANGE),
                        new MetricViolation(Metric.EXECUTION_SUCCESS_RATE, MetricViolationReason.THRESHOLD_OUT_OF_RANGE)),
                twoRangeViolations);

        List<PolicyViolation> nonGatingAndEmptyViolations = QualityGatePolicy.validate(
                new MetricPolicyInput(false, 0.9),
                new MetricPolicyInput(false, null),
                new MetricPolicyInput(null, 0.8));

        assertEquals(
                List.of(
                        new MetricViolation(
                                Metric.ASSERTION_PASS_RATE,
                                MetricViolationReason.THRESHOLD_FOR_NON_GATING_METRIC),
                        new MetricViolation(
                                Metric.RESPONSE_RECEIPT_RATE,
                                MetricViolationReason.THRESHOLD_FOR_NON_GATING_METRIC),
                        NoGatingMetricViolation.INSTANCE),
                nonGatingAndEmptyViolations);
    }
}
