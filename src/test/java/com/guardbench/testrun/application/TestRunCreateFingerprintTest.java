package com.guardbench.testrun.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.guardbench.testrun.domain.QualityGatePolicy;
import com.guardbench.testrun.domain.QualityGatePolicy.MetricPolicy;
import com.guardbench.testrun.domain.QualityGatePolicy.MetricPolicyInput;

class TestRunCreateFingerprintTest {

    @Test
    @DisplayName("같은 Quality Gate 정책은 같은 fingerprint를 만든다")
    void samePolicyProducesSameFingerprint() {
        assertEquals(
                fingerprint(QualityGatePolicy.defaultPolicy()),
                fingerprint(new QualityGatePolicy(
                        MetricPolicy.gatedAt(0.95), MetricPolicy.gatedAt(0.95), MetricPolicy.notGated())));
    }

    @Test
    @DisplayName("생략한 정책을 기본값으로 채운 결과와 같은 값을 명시한 정책은 같은 fingerprint를 만든다")
    void partialPolicyResolvedWithDefaultsMatchesExplicitPolicyFingerprint() {
        QualityGatePolicy resolvedDefault = QualityGatePolicy.resolve(
                new MetricPolicyInput(null, null), null, null);
        QualityGatePolicy resolvedPartial = QualityGatePolicy.resolve(
                null,
                new MetricPolicyInput(null, 0.9),
                new MetricPolicyInput(true, null));
        QualityGatePolicy explicitPartial = new QualityGatePolicy(
                MetricPolicy.gatedAt(0.95),
                MetricPolicy.gatedAt(0.9),
                MetricPolicy.gatedAt(0.95));

        assertEquals(fingerprint(QualityGatePolicy.defaultPolicy()), fingerprint(resolvedDefault));
        assertEquals(fingerprint(explicitPartial), fingerprint(resolvedPartial));
    }

    @Test
    @DisplayName("지표별 반영 여부나 기준이 하나라도 다르면 fingerprint가 다르다")
    void everyPartOfPolicyChangesFingerprint() {
        MetricPolicy on = MetricPolicy.gatedAt(0.95);
        MetricPolicy off = MetricPolicy.notGated();
        MetricPolicy other = MetricPolicy.gatedAt(0.9);
        List<QualityGatePolicy> policies = List.of(
                new QualityGatePolicy(on, on, off),
                new QualityGatePolicy(other, on, off),
                new QualityGatePolicy(on, other, off),
                new QualityGatePolicy(on, on, on),
                new QualityGatePolicy(on, on, other),
                new QualityGatePolicy(off, on, off),
                new QualityGatePolicy(on, off, off),
                new QualityGatePolicy(on, off, on),
                new QualityGatePolicy(off, on, on));

        long distinct = policies.stream().map(TestRunCreateFingerprintTest::fingerprint).distinct().count();

        assertEquals(policies.size(), distinct);
        assertNotEquals(fingerprint(policies.get(0)), fingerprint(policies.get(1)));
    }

    private static String fingerprint(QualityGatePolicy policy) {
        return TestRunCreateFingerprint.of(new TestRunCreateIntent(
                1L, "HTTP_ENDPOINT", "https://example.com/v1/chat/completions", "v1", "test-model", policy));
    }
}
