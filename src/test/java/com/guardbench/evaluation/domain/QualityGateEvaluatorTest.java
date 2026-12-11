package com.guardbench.evaluation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class QualityGateEvaluatorTest {

    private static final TestRunEvaluationReference REFERENCE =
            new TestRunEvaluationReference(1L);
    private static final Instant CREATED_AT = Instant.parse("2026-08-26T00:00:00Z");
    private final QualityGateEvaluator evaluator = new QualityGateEvaluator();

    @Nested
    @DisplayName("현재 Run metric 계산")
    class MetricCalculation {

        @Test
        @DisplayName("기대 일치율은 평가 가능한 Assertion, 나머지 두 지표는 전체 Snapshot을 분모로 계산한다")
        void calculatesCurrentRunMetricsWithIndependentDenominators() {
            QualityGateMetrics metrics = evaluator.evaluate(
                    REFERENCE, evaluations(2, 1), 5L, 3L, 4L,
                    criteria(0.95, 0.95, 0.95), CREATED_AT).metrics();

            assertEquals(2.0 / 3.0, metrics.assertionPassRate().value());
            assertEquals(0.6, metrics.executionSuccessRate().value());
            assertEquals(0.8, metrics.responseReceiptRate().value());
        }

        @Test
        @DisplayName("반영하지 않는 지표도 값은 계산하고 기준과 통과 여부는 비운다")
        void keepsValueOfNonGatingMetricWithoutDecision() {
            QualityGateMetric receipt = evaluator.evaluate(
                    REFERENCE, evaluations(20, 0), 20L, 20L, 10L,
                    criteria(0.95, 0.95, null), CREATED_AT).metrics().responseReceiptRate();

            assertEquals(0.5, receipt.value());
            assertEquals(false, receipt.gating());
            assertNull(receipt.threshold());
            assertNull(receipt.passed());
        }
    }

    @Nested
    @DisplayName("반영 지표 조합")
    class GatingCombinations {

        @ParameterizedTest(name = "기대 일치율={0}, 실행 성공률={1}, 응답 수신률={2}")
        @CsvSource({
                "true,false,false",
                "false,true,false",
                "false,false,true",
                "true,true,false",
                "true,false,true",
                "false,true,true",
                "true,true,true"
        })
        @DisplayName("반영 지표가 모두 기준을 만족하면 반영하지 않는 지표가 0이어도 PASS다")
        void passesWhenEveryGatingMetricPasses(boolean assertion, boolean execution, boolean receipt) {
            QualityGateResult result = evaluator.evaluate(
                    REFERENCE,
                    assertion ? evaluations(2, 0) : evaluations(0, 2),
                    2L,
                    execution ? 2L : 0L,
                    receipt ? 2L : 0L,
                    criteria(gate(assertion), gate(execution), gate(receipt)),
                    CREATED_AT);

            assertEquals(QualityGateStatus.PASS, result.status());
            assertEquals(assertion ? true : null, result.metrics().assertionPassRate().passed());
            assertEquals(execution ? true : null, result.metrics().executionSuccessRate().passed());
            assertEquals(receipt ? true : null, result.metrics().responseReceiptRate().passed());
        }

        @ParameterizedTest(name = "기대 일치율={0}, 실행 성공률={1}, 응답 수신률={2}")
        @CsvSource({
                "true,false,false",
                "false,true,false",
                "false,false,true",
                "true,true,false",
                "true,false,true",
                "false,true,true",
                "true,true,true"
        })
        @DisplayName("반영 지표가 기준 미달이면 반영하지 않는 지표가 1이어도 FAIL이다")
        void failsWhenGatingMetricsAreBelowThreshold(boolean assertion, boolean execution, boolean receipt) {
            QualityGateResult result = evaluator.evaluate(
                    REFERENCE,
                    assertion ? evaluations(0, 2) : evaluations(2, 0),
                    2L,
                    execution ? 0L : 2L,
                    receipt ? 0L : 2L,
                    criteria(gate(assertion), gate(execution), gate(receipt)),
                    CREATED_AT);

            assertEquals(QualityGateStatus.FAIL, result.status());
            assertEquals(assertion ? false : null, result.metrics().assertionPassRate().passed());
            assertEquals(execution ? false : null, result.metrics().executionSuccessRate().passed());
            assertEquals(receipt ? false : null, result.metrics().responseReceiptRate().passed());
        }

        @Test
        @DisplayName("반영하는 지표가 하나도 없는 기준은 거부한다")
        void rejectsCriteriaWithoutGatingMetric() {
            assertThrows(IllegalArgumentException.class, () -> criteria((Double) null, null, null));
        }
    }

    @Nested
    @DisplayName("경계값")
    class Boundaries {

        @Test
        @DisplayName("세 값이 기준과 같으면 PASS다")
        void passesAtInclusiveRateBoundaries() {
            QualityGateResult result = evaluator.evaluate(
                    REFERENCE, evaluations(19, 1), 20L, 19L, 19L,
                    criteria(0.95, 0.95, 0.95), CREATED_AT);

            assertEquals(QualityGateStatus.PASS, result.status());
            assertEquals(0.95, result.metrics().assertionPassRate().value());
            assertEquals(true, result.metrics().assertionPassRate().passed());
            assertEquals(true, result.metrics().executionSuccessRate().passed());
            assertEquals(true, result.metrics().responseReceiptRate().passed());
            assertEquals(CREATED_AT, result.createdAt());
        }

        @Test
        @DisplayName("기준 바로 아래 값은 반올림하지 않고 실패한다")
        void failsImmediatelyBelowInclusiveRateBoundary() {
            QualityGateMetric metric = QualityGateMetric.evaluate(0.94999, new QualityGateCriterion(true, 0.95));

            assertEquals(false, metric.passed());
        }
    }

    @Nested
    @DisplayName("계산할 수 없는 지표")
    class UnmeasuredMetrics {

        @ParameterizedTest(name = "기대 일치율={0}, 실행 성공률={1}, 응답 수신률={2}")
        @CsvSource(nullValues = "null", value = {
                "null,1.0,1.0",
                "1.0,null,1.0",
                "1.0,1.0,null"
        })
        @DisplayName("반영 지표 하나를 계산할 수 없고 미달 지표가 없으면 NOT_EVALUATED다")
        void returnsNotEvaluatedWhenGatingMetricIsUnmeasured(Double assertion, Double execution, Double receipt) {
            QualityGateCriterion criterion = new QualityGateCriterion(true, 0.95);

            QualityGateResult result = QualityGateResult.of(
                    REFERENCE,
                    new QualityGateMetrics(
                            QualityGateMetric.evaluate(assertion, criterion),
                            QualityGateMetric.evaluate(execution, criterion),
                            QualityGateMetric.evaluate(receipt, criterion)),
                    CREATED_AT);

            assertEquals(QualityGateStatus.NOT_EVALUATED, result.status());
        }

        @Test
        @DisplayName("평가 가능한 Assertion이 없으면 기대 일치율만 비우고 나머지 값은 남긴다")
        void keepsOtherValuesWithoutAssertions() {
            QualityGateResult result = evaluator.evaluate(
                    REFERENCE, List.of(), 2L, 2L, 2L, criteria(0.95, 0.95, null), CREATED_AT);

            assertEquals(QualityGateStatus.NOT_EVALUATED, result.status());
            assertNull(result.metrics().assertionPassRate().value());
            assertNull(result.metrics().assertionPassRate().passed());
            assertEquals(0.95, result.metrics().assertionPassRate().threshold());
            assertEquals(1.0, result.metrics().executionSuccessRate().value());
            assertEquals(1.0, result.metrics().responseReceiptRate().value());
        }

        @Test
        @DisplayName("계산할 수 없는 지표를 반영하지 않으면 판정에 영향이 없다")
        void ignoresUnmeasuredNonGatingMetric() {
            QualityGateResult result = evaluator.evaluate(
                    REFERENCE, List.of(), 2L, 2L, 2L, criteria(null, 0.95, null), CREATED_AT);

            assertEquals(QualityGateStatus.PASS, result.status());
        }

        @Test
        @DisplayName("계산할 수 없는 반영 지표가 있어도 다른 반영 지표가 미달이면 FAIL이 우선한다")
        void failTakesPrecedenceOverNotEvaluated() {
            QualityGateResult result = evaluator.evaluate(
                    REFERENCE, List.of(), 2L, 0L, 0L, criteria(0.95, 0.9, null), CREATED_AT);

            assertEquals(QualityGateStatus.FAIL, result.status());
            assertNull(result.metrics().assertionPassRate().passed());
            assertEquals(false, result.metrics().executionSuccessRate().passed());
        }
    }

    @Nested
    @DisplayName("executionOutcome ERROR인 Run")
    class ErrorRun {

        @Test
        @DisplayName("대상 준비 실패로 실행하지 않은 Run은 세 지표 값이 모두 없고 NOT_EVALUATED다")
        void leavesEveryValueEmptyWhenNothingWasExecuted() {
            QualityGateResult result = QualityGateResult.notExecuted(
                    REFERENCE, criteria(0.95, 0.9, null), CREATED_AT);

            assertEquals(QualityGateStatus.NOT_EVALUATED, result.status());
            assertNull(result.metrics().assertionPassRate().value());
            assertNull(result.metrics().executionSuccessRate().value());
            assertNull(result.metrics().responseReceiptRate().value());
            assertNull(result.metrics().executionSuccessRate().passed());
            assertEquals(0.9, result.metrics().executionSuccessRate().threshold());
        }

        @Test
        @DisplayName("실행했지만 성공이 0건인 Run은 지표를 계산한다")
        void calculatesMetricsWhenExecutedWithoutSuccess() {
            QualityGateResult result = evaluator.evaluate(
                    REFERENCE, List.of(), 2L, 0L, 2L, criteria(0.95, 0.9, null), CREATED_AT);

            assertEquals(QualityGateStatus.FAIL, result.status());
            assertEquals(0.0, result.metrics().executionSuccessRate().value());
            assertEquals(1.0, result.metrics().responseReceiptRate().value());
        }
    }

    private static Double gate(boolean gating) {
        return gating ? 1.0 : null;
    }

    /** threshold가 null인 지표는 판정에 반영하지 않는다. */
    private static QualityGateCriteria criteria(Double assertion, Double execution, Double receipt) {
        return new QualityGateCriteria(
                new QualityGateCriterion(assertion != null, assertion),
                new QualityGateCriterion(execution != null, execution),
                new QualityGateCriterion(receipt != null, receipt));
    }

    private static List<SnapshotEvaluation> evaluations(int passCount, int failCount) {
        List<SnapshotEvaluation> evaluations = new ArrayList<>();
        for (long id = 1; id <= passCount; id++) {
            evaluations.add(evaluation(id, AssertionStatus.PASS));
        }
        for (long id = passCount + 1L; id <= passCount + failCount; id++) {
            evaluations.add(evaluation(id, AssertionStatus.FAIL));
        }
        return evaluations;
    }

    private static SnapshotEvaluation evaluation(long reference, AssertionStatus assertionStatus) {
        return new SnapshotEvaluation(
                new SnapshotEvaluationReference(reference),
                new AssertionResult(assertionStatus),
                null,
                CREATED_AT);
    }
}
