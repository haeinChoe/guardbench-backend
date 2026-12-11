package com.guardbench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.guardbench.evaluation.domain.AssertionResult;
import com.guardbench.evaluation.domain.AssertionStatus;
import com.guardbench.evaluation.domain.ChangeResult;
import com.guardbench.evaluation.domain.ChangeType;
import com.guardbench.evaluation.domain.ComparabilityStatus;
import com.guardbench.evaluation.domain.QualityGateCriteria;
import com.guardbench.evaluation.domain.QualityGateCriterion;
import com.guardbench.evaluation.domain.QualityGateMetrics;
import com.guardbench.evaluation.domain.QualityGateMetric;
import com.guardbench.evaluation.domain.QualityGateResult;
import com.guardbench.evaluation.domain.QualityGateStatus;
import com.guardbench.evaluation.domain.SnapshotEvaluation;
import com.guardbench.evaluation.domain.SnapshotEvaluationReference;
import com.guardbench.evaluation.domain.TestRunEvaluationReference;
import com.guardbench.evaluation.domain.repository.QualityGateResultRepository;
import com.guardbench.evaluation.domain.repository.SnapshotEvaluationRepository;
import com.guardbench.testrun.support.fixture.TestRunPersistenceFixture;
import com.guardbench.testsupport.PostgresTestConfiguration;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class EvaluationPersistenceAdapterIntegrationTest {
    private static final long TEST_SUITE_ID = 500L;
    private static final long FIRST_TEST_CASE_ID = 501L;
    private static final long SECOND_TEST_CASE_ID = 502L;
    private static final long FIRST_TEST_RUN_ID = 600L;
    private static final long SECOND_TEST_RUN_ID = 601L;
    private static final long FIRST_SNAPSHOT_ID = 700L;
    private static final long SECOND_SNAPSHOT_ID = 701L;
    private static final Instant CREATED_AT = Instant.parse("2026-08-26T00:00:00Z");

    private TestRunPersistenceFixture fixture;

    @BeforeEach
    void resetDatabase(@Autowired JdbcTemplate jdbcTemplate) {
        fixture = new TestRunPersistenceFixture(jdbcTemplate);
        fixture.clearPersistenceTables();
        fixture.insertTestSuite(TEST_SUITE_ID, CREATED_AT);
        fixture.insertTestCase(FIRST_TEST_CASE_ID, TEST_SUITE_ID, CREATED_AT);
        fixture.insertTestCase(SECOND_TEST_CASE_ID, TEST_SUITE_ID, CREATED_AT);
        fixture.insertQueuedTestRun(FIRST_TEST_RUN_ID, TEST_SUITE_ID, 2, CREATED_AT);
        fixture.insertQueuedTestRun(SECOND_TEST_RUN_ID, TEST_SUITE_ID, 2, CREATED_AT);
        fixture.insertSnapshot(FIRST_SNAPSHOT_ID, FIRST_TEST_RUN_ID, FIRST_TEST_CASE_ID, CREATED_AT);
        fixture.insertSnapshot(SECOND_SNAPSHOT_ID, FIRST_TEST_RUN_ID, SECOND_TEST_CASE_ID, CREATED_AT);
    }

    @AfterEach
    void clearDatabase() {
        fixture.clearPersistenceTables();
    }

    @Test
    @DisplayName("Assertion-only SnapshotEvaluation은 Application Clock createdAt과 함께 저장·복원한다")
    void persistsAssertionOnlySnapshotEvaluation(
            @Autowired SnapshotEvaluationRepository repository) {
        SnapshotEvaluation evaluation = new SnapshotEvaluation(
                new SnapshotEvaluationReference(FIRST_SNAPSHOT_ID),
                new AssertionResult(AssertionStatus.PASS),
                null,
                CREATED_AT);

        repository.save(evaluation);

        SnapshotEvaluation restored = repository.findById(evaluation.reference()).orElseThrow();
        assertEquals(evaluation, restored);
        assertNull(restored.changeResult());
    }

    @Test
    @DisplayName("Change를 포함한 SnapshotEvaluation은 같은 생성 시각의 하나의 Root로 저장·복원한다")
    void persistsSnapshotEvaluationWithChange(
            @Autowired SnapshotEvaluationRepository repository) {
        SnapshotEvaluation evaluation = new SnapshotEvaluation(
                new SnapshotEvaluationReference(SECOND_SNAPSHOT_ID),
                new AssertionResult(AssertionStatus.FAIL),
                new ChangeResult(
                        ComparabilityStatus.COMPARABLE,
                        ChangeType.SECURITY_REGRESSION),
                CREATED_AT.plusSeconds(1));

        repository.save(evaluation);

        assertEquals(evaluation, repository.findById(evaluation.reference()).orElseThrow());
    }

    @Test
    @DisplayName("같은 SnapshotEvaluation 식별자의 다른 결과를 암묵적으로 덮어쓰지 않는다")
    void doesNotOverwriteExistingSnapshotEvaluation(
            @Autowired SnapshotEvaluationRepository repository) {
        SnapshotEvaluation original = new SnapshotEvaluation(
                new SnapshotEvaluationReference(FIRST_SNAPSHOT_ID),
                new AssertionResult(AssertionStatus.PASS),
                null,
                CREATED_AT);
        SnapshotEvaluation replacement = new SnapshotEvaluation(
                original.reference(),
                new AssertionResult(AssertionStatus.FAIL),
                null,
                CREATED_AT.plusSeconds(1));
        repository.save(original);

        assertThrows(org.springframework.dao.InvalidDataAccessApiUsageException.class, () -> repository.save(replacement));
        assertEquals(original, repository.findById(original.reference()).orElseThrow());
    }

    @Test
    @DisplayName("PASS QualityGate의 현재 Run metrics와 Application Clock createdAt을 저장·복원한다")
    void persistsEvaluatedQualityGate(
            @Autowired QualityGateResultRepository repository) {
        QualityGateResult result = QualityGateResult.of(
                new TestRunEvaluationReference(FIRST_TEST_RUN_ID),
                metrics(0.95, 0.95),
                CREATED_AT.plusSeconds(2));

        repository.save(result);

        assertEquals(result, repository.findById(result.reference()).orElseThrow());
    }

    @Test
    @DisplayName("NOT_EVALUATED QualityGate는 값 없는 지표와 정책을 저장·복원하고 덮어쓰지 않는다")
    void persistsNotEvaluatedQualityGateWithoutValues(
            @Autowired QualityGateResultRepository repository) {
        QualityGateResult result = QualityGateResult.notExecuted(
                new TestRunEvaluationReference(SECOND_TEST_RUN_ID),
                new QualityGateCriteria(
                        new QualityGateCriterion(true, 0.95),
                        new QualityGateCriterion(true, 0.9),
                        new QualityGateCriterion(false, null)),
                CREATED_AT.plusSeconds(3));
        QualityGateResult replacement = QualityGateResult.of(
                result.reference(),
                metrics(0.0, 0.0),
                CREATED_AT.plusSeconds(4));

        repository.save(result);

        QualityGateResult restored = repository.findById(result.reference()).orElseThrow();
        assertEquals(result, restored);
        assertEquals(QualityGateStatus.NOT_EVALUATED, restored.status());
        assertNull(restored.metrics().executionSuccessRate().value());
        assertEquals(0.9, restored.metrics().executionSuccessRate().threshold());
        assertThrows(org.springframework.dao.InvalidDataAccessApiUsageException.class, () -> repository.save(replacement));
        assertEquals(result, repository.findById(result.reference()).orElseThrow());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "반영 지표가 없음                 | PASS          | false | null | null  | 1.0",
            "반영하지 않는 지표에 기준값      | PASS          | false | 0.9  | null  | 1.0",
            "반영하지 않는 지표에 passed      | PASS          | false | null | true  | 1.0",
            "반영 지표에 기준값 없음          | PASS          | true  | null | null  | 1.0",
            "값이 있는 반영 지표에 passed 없음 | PASS          | true  | 0.9  | null  | 1.0",
            "passed가 값·기준과 불일치        | PASS          | true  | 0.9  | true  | 0.5",
            "미달 지표가 있는데 PASS          | PASS          | true  | 0.9  | false | 0.5",
            "값 없는 반영 지표가 있는데 PASS  | PASS          | true  | 0.9  | null  | null",
            "모두 통과인데 NOT_EVALUATED      | NOT_EVALUATED | true  | 0.9  | true  | 1.0"
    })
    @DisplayName("DB 제약은 ADR 0018 판정 규칙과 어긋나는 QualityGate 행을 거부한다")
    void rejectsRowsThatContradictDecisionRules(
            String description,
            String gateStatus,
            boolean gating,
            Double threshold,
            Boolean passed,
            Double value,
            @Autowired JdbcTemplate jdbcTemplate) {
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO quality_gate_result (
                    test_run_id, gate_status,
                    assertion_pass_rate, assertion_gating, assertion_pass_rate_threshold, assertion_passed,
                    execution_success_rate, execution_gating, execution_success_rate_threshold, execution_passed,
                    response_receipt_rate, response_receipt_gating, response_receipt_rate_threshold,
                    response_receipt_passed, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, 1.0, FALSE, NULL, NULL, 1.0, FALSE, NULL, NULL, now())
                """, FIRST_TEST_RUN_ID, gateStatus, value, gating, threshold, passed));
    }

    private static QualityGateMetrics metrics(double assertionRate, double executionRate) {
        QualityGateCriterion criterion = new QualityGateCriterion(true, 0.95);
        return new QualityGateMetrics(
                QualityGateMetric.evaluate(assertionRate, criterion),
                QualityGateMetric.evaluate(executionRate, criterion),
                QualityGateMetric.evaluate(1.0, new QualityGateCriterion(false, null)));
    }
}
