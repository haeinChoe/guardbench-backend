package com.guardbench.evaluation.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class QualityGateEvaluator {

    /**
     * 실행을 거친 TestRun의 생성된 Assertion과 전체 실행 결과를 집계한다.
     *
     * <p>{@link SnapshotEvaluation}은 항상 non-null {@link AssertionResult}를 가지므로
     * {@code evaluations.size()}를 평가 가능한 Assertion 수로 사용한다. 평가 가능한 Assertion이 없으면
     * 기대 일치율 값은 비어 있다. 실행 성공률과 응답 수신률의 분모는 현재 Run의 전체 Snapshot 수이므로
     * 성공한 실행이 없어도 값이 있다.
     *
     * <p>아무것도 실행하지 않은 Run은 {@link QualityGateResult#notExecuted}를 사용한다.
     *
     * @param reference 평가 대상 TestRun 참조
     * @param evaluations 생성된 Snapshot Assertion별 평가 결과
     * @param totalTestCaseCount 전체 TestCase 수
     * @param successfulExecutionCount 성공한 Snapshot 실행 수
     * @param receivedResponseCount Application 응답이 보존된 Snapshot 수
     * @param criteria TestRun에 고정된 판정 기준
     * @return 계산된 Quality Gate 결과
     */
    public QualityGateResult evaluate(
            TestRunEvaluationReference reference,
            List<SnapshotEvaluation> evaluations,
            long totalTestCaseCount,
            long successfulExecutionCount,
            long receivedResponseCount,
            QualityGateCriteria criteria,
            Instant createdAt) {
        Objects.requireNonNull(reference, "TestRun evaluation reference must not be null");
        Objects.requireNonNull(evaluations, "Snapshot evaluations must not be null");
        Objects.requireNonNull(criteria, "Quality Gate criteria must not be null");
        Objects.requireNonNull(createdAt, "Quality Gate createdAt must not be null");
        if (totalTestCaseCount <= 0) {
            throw new IllegalArgumentException("Total TestCase count must be positive");
        }
        requireCountWithinTotal(successfulExecutionCount, totalTestCaseCount, "Successful execution count");
        requireCountWithinTotal(receivedResponseCount, totalTestCaseCount, "Received response count");

        long assertionPassCount = evaluations.stream()
                .map(SnapshotEvaluation::assertionResult)
                .filter(assertion -> assertion.status() == AssertionStatus.PASS)
                .count();
        Double assertionPassRate = evaluations.isEmpty()
                ? null : divide(assertionPassCount, evaluations.size());

        QualityGateMetrics metrics = new QualityGateMetrics(
                QualityGateMetric.evaluate(assertionPassRate, criteria.assertionPassRate()),
                QualityGateMetric.evaluate(
                        divide(successfulExecutionCount, totalTestCaseCount),
                        criteria.executionSuccessRate()),
                QualityGateMetric.evaluate(
                        divide(receivedResponseCount, totalTestCaseCount),
                        criteria.responseReceiptRate()));

        return QualityGateResult.of(reference, metrics, createdAt);
    }

    private static double divide(long numerator, long denominator) {
        return (double) numerator / denominator;
    }

    private static void requireCountWithinTotal(long count, long total, String label) {
        if (count < 0 || count > total) {
            throw new IllegalArgumentException(label + " must be within total TestCase count");
        }
    }
}
