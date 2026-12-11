package com.guardbench.testrun.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.guardbench.testrun.domain.QualityGatePolicy.MetricPolicy;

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
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, 1.0})
    @DisplayName("경계값 0과 1은 기준값으로 허용한다")
    void acceptsBoundaryThreshold(double threshold) {
        assertEquals(threshold, MetricPolicy.gatedAt(threshold).threshold());
    }
}
