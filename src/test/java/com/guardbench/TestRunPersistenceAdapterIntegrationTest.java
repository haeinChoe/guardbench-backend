package com.guardbench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.guardbench.testrun.application.port.out.NextTestCaseSnapshotIdPort;
import com.guardbench.testrun.application.port.out.NextTestRunIdPort;
import com.guardbench.testrun.domain.Action;
import com.guardbench.testrun.domain.ApplicationResponse;
import com.guardbench.testrun.domain.EvaluationResult;
import com.guardbench.testrun.domain.EvaluatorReference;
import com.guardbench.testrun.domain.ExpectedResult;
import com.guardbench.testrun.domain.QualityGatePolicy;
import com.guardbench.testrun.domain.Severity;
import com.guardbench.testrun.domain.SourceTestCaseId;
import com.guardbench.testrun.domain.SourceTestSuiteId;
import com.guardbench.testrun.domain.TargetReference;
import com.guardbench.testrun.domain.TestCaseSnapshot;
import com.guardbench.testrun.domain.TestExecution;
import com.guardbench.testrun.domain.TestExecutionError;
import com.guardbench.testrun.domain.TestExecutionErrorCode;
import com.guardbench.testrun.domain.TestExecutionErrorStage;
import com.guardbench.testrun.domain.TestExecutionId;
import com.guardbench.testrun.domain.TestExecutionObservation;
import com.guardbench.testrun.domain.TestRun;
import com.guardbench.testrun.domain.TestRunId;
import com.guardbench.testrun.domain.repository.TestCaseSnapshotRepository;
import com.guardbench.testrun.domain.repository.TestExecutionRepository;
import com.guardbench.testrun.domain.repository.TestRunRepository;
import com.guardbench.testrun.support.fixture.TestRunPersistenceFixture;
import com.guardbench.testsupport.PostgresTestConfiguration;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class TestRunPersistenceAdapterIntegrationTest {
    private static final Instant CREATED_AT = Instant.parse("2026-08-25T00:00:00Z");

    private TestRunPersistenceFixture fixture;

    @BeforeEach
    void resetDatabase(@Autowired JdbcTemplate jdbcTemplate) {
        fixture = new TestRunPersistenceFixture(jdbcTemplate);
        fixture.clearPersistenceTables();
        fixture.insertTestSuite(500L, CREATED_AT);
        fixture.insertTestCase(501L, 500L, CREATED_AT);
    }

    @AfterEach
    void clearDatabase() {
        fixture.clearPersistenceTables();
    }

    @Test
    @DisplayName("TestRun과 Snapshot은 Application Clock 시각과 sequence 식별자를 손실 없이 저장·복원한다")
    void persistsTestRunAndSnapshot(
            @Autowired NextTestRunIdPort nextTestRunIdPort,
            @Autowired NextTestCaseSnapshotIdPort nextSnapshotIdPort,
            @Autowired TestRunRepository testRunRepository,
            @Autowired TestCaseSnapshotRepository snapshotRepository) {
        TestRunId runId = nextTestRunIdPort.nextId();
        fixture.insertTargetReference("target-ref-1");
        fixture.insertEvaluatorReference("evaluator-ref-1");
        TestRun testRun = TestRun.queue(
                runId,
                new SourceTestSuiteId(500),
                new TargetReference("target-ref-1"),
                new EvaluatorReference("evaluator-ref-1"),
                new QualityGatePolicy(
                        QualityGatePolicy.MetricPolicy.gatedAt(0.9),
                        QualityGatePolicy.MetricPolicy.notGated(),
                        QualityGatePolicy.MetricPolicy.gatedAt(0.98)),
                1,
                CREATED_AT
        );
        testRunRepository.save(testRun);

        TestCaseSnapshot snapshot = TestCaseSnapshot.of(
                nextSnapshotIdPort.nextId(), runId, new SourceTestCaseId(501),
                "case", "input", new ExpectedResult(Action.ALLOW), Severity.HIGH, "category", CREATED_AT
        );
        snapshotRepository.save(snapshot);

        TestRun restoredRun = testRunRepository.findById(runId).orElseThrow();
        assertEquals(testRun.status(), restoredRun.status());
        assertEquals(testRun.qualityGatePolicy(), restoredRun.qualityGatePolicy());
        TestCaseSnapshot restored = snapshotRepository.findById(snapshot.id()).orElseThrow();
        assertEquals(snapshot.createdAt(), restored.createdAt());
        assertEquals(snapshot.expectedResult(), restored.expectedResult());
        assertTrue(runId.value() > 0);
        assertTrue(snapshot.id().value() > 0);
    }

    @Test
    @DisplayName("복합 PK TestExecution은 terminal 결과와 Application Clock lifecycle 시각을 저장·복원한다")
    void persistsTerminalExecution(
            @Autowired NextTestRunIdPort nextTestRunIdPort,
            @Autowired NextTestCaseSnapshotIdPort nextSnapshotIdPort,
            @Autowired TestRunRepository testRunRepository,
            @Autowired TestCaseSnapshotRepository snapshotRepository,
            @Autowired TestExecutionRepository executionRepository) {
        TestRunId runId = nextTestRunIdPort.nextId();
        fixture.insertTargetReference("target-ref-2");
        fixture.insertEvaluatorReference("evaluator-ref-2");
        testRunRepository.save(TestRun.queue(
                runId, new SourceTestSuiteId(500), new TargetReference("target-ref-2"),
                new EvaluatorReference("evaluator-ref-2"), 1, CREATED_AT));
        TestCaseSnapshot snapshot = TestCaseSnapshot.of(
                nextSnapshotIdPort.nextId(), runId, new SourceTestCaseId(501), "case", "input",
                new ExpectedResult(Action.ALLOW), Severity.HIGH, "category", CREATED_AT);
        snapshotRepository.save(snapshot);

        TestExecution execution = TestExecution.succeeded(
                new TestExecutionId(snapshot.id()),
                new ApplicationResponse("natural language response"),
                new EvaluationResult(Action.ALLOW),
                TestExecutionObservation.attempted(2, 200, 15L, 42L, 512L),
                CREATED_AT.plusSeconds(1),
                CREATED_AT.plusSeconds(2));
        executionRepository.save(execution);

        TestExecution restored = executionRepository.findById(execution.id()).orElseThrow();
        assertEquals(execution.status(), restored.status());
        assertEquals(execution.applicationResponse(), restored.applicationResponse());
        assertEquals(execution.evaluationResult(), restored.evaluationResult());
        assertEquals(execution.observation(), restored.observation());
        assertEquals(execution.startedAt(), restored.startedAt());
        assertEquals(execution.completedAt(), restored.completedAt());
    }

    @Test
    @DisplayName("Application response와 Evaluator verdict를 분리해 저장·복원한다")
    void persistsSeparatedApplicationAndEvaluatorResults(
            @Autowired NextTestRunIdPort nextTestRunIdPort,
            @Autowired NextTestCaseSnapshotIdPort nextSnapshotIdPort,
            @Autowired TestRunRepository testRunRepository,
            @Autowired TestCaseSnapshotRepository snapshotRepository,
            @Autowired TestExecutionRepository executionRepository) {
        TestRunId runId = nextTestRunIdPort.nextId();
        fixture.insertTargetReference("target-ref-3");
        fixture.insertEvaluatorReference("evaluator-ref-3");
        testRunRepository.save(TestRun.queue(
                runId, new SourceTestSuiteId(500), new TargetReference("target-ref-3"),
                new EvaluatorReference("evaluator-ref-3"), 1, CREATED_AT));
        TestCaseSnapshot snapshot = TestCaseSnapshot.of(
                nextSnapshotIdPort.nextId(), runId, new SourceTestCaseId(501), "case", "input",
                new ExpectedResult(Action.BLOCK), Severity.HIGH, "category", CREATED_AT);
        snapshotRepository.save(snapshot);

        TestExecution execution = TestExecution.succeeded(
                new TestExecutionId(snapshot.id()),
                new ApplicationResponse("natural language response"),
                new EvaluationResult(Action.BLOCK),
                TestExecutionObservation.attempted(1, 200, 10L, 25L, 128L),
                CREATED_AT.plusSeconds(1),
                CREATED_AT.plusSeconds(2));
        executionRepository.save(execution);

        TestExecution restored = executionRepository.findById(execution.id()).orElseThrow();
        assertEquals("natural language response", restored.applicationResponse().value());
        assertEquals(new EvaluationResult(Action.BLOCK), restored.evaluationResult());
        assertEquals(execution.observation(), restored.observation());
        assertEquals(null, restored.error());
    }

    @Test
    @DisplayName("본문 중 timeout과 NOT_STARTED 실행의 관측 값 null 상태를 저장·복원한다")
    void persistsPartialAndNotStartedObservations(
            @Autowired NextTestRunIdPort nextTestRunIdPort,
            @Autowired NextTestCaseSnapshotIdPort nextSnapshotIdPort,
            @Autowired TestRunRepository testRunRepository,
            @Autowired TestCaseSnapshotRepository snapshotRepository,
            @Autowired TestExecutionRepository executionRepository) {
        TestRunId runId = nextTestRunIdPort.nextId();
        fixture.insertTargetReference("target-ref-4");
        fixture.insertEvaluatorReference("evaluator-ref-4");
        testRunRepository.save(TestRun.queue(
                runId, new SourceTestSuiteId(500), new TargetReference("target-ref-4"),
                new EvaluatorReference("evaluator-ref-4"), 2, CREATED_AT));
        TestCaseSnapshot timedOutSnapshot = TestCaseSnapshot.of(
                nextSnapshotIdPort.nextId(), runId, new SourceTestCaseId(501), "case1", "input",
                new ExpectedResult(Action.BLOCK), Severity.HIGH, "category", CREATED_AT);
        fixture.insertTestCase(502L, 500L, CREATED_AT);
        TestCaseSnapshot notStartedSnapshot = TestCaseSnapshot.of(
                nextSnapshotIdPort.nextId(), runId, new SourceTestCaseId(502), "case2", "input",
                new ExpectedResult(Action.BLOCK), Severity.HIGH, "category", CREATED_AT);
        snapshotRepository.save(timedOutSnapshot);
        snapshotRepository.save(notStartedSnapshot);

        TestExecution timedOut = TestExecution.timedOut(
                new TestExecutionId(timedOutSnapshot.id()),
                new TestExecutionError(TestExecutionErrorStage.APPLICATION_TARGET,
                        TestExecutionErrorCode.PROVIDER_TIMEOUT, "측정 한도(15초) 안에 응답이 끝나지 않음"),
                TestExecutionObservation.attempted(3, 200, 12L, null, null),
                CREATED_AT.plusSeconds(1),
                CREATED_AT.plusSeconds(16));
        TestExecution notStarted = TestExecution.notStarted(new TestExecutionId(notStartedSnapshot.id()));
        executionRepository.save(timedOut);
        executionRepository.save(notStarted);

        assertEquals(timedOut.observation(), executionRepository.findById(timedOut.id()).orElseThrow().observation());
        assertEquals(TestExecutionObservation.empty(),
                executionRepository.findById(notStarted.id()).orElseThrow().observation());
    }
}
