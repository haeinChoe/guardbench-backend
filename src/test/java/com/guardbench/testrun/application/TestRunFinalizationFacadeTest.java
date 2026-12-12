package com.guardbench.testrun.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.guardbench.testrun.application.port.out.LockTestRunPort;
import com.guardbench.testrun.domain.Action;
import com.guardbench.testrun.domain.ApplicationResponse;
import com.guardbench.testrun.domain.EvaluationResult;
import com.guardbench.testrun.domain.EvaluatorReference;
import com.guardbench.testrun.domain.ExpectedResult;
import com.guardbench.testrun.domain.Severity;
import com.guardbench.testrun.domain.SourceTestCaseId;
import com.guardbench.testrun.domain.SourceTestSuiteId;
import com.guardbench.testrun.domain.TargetReference;
import com.guardbench.testrun.domain.TestCaseSnapshot;
import com.guardbench.testrun.domain.TestCaseSnapshotId;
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

/** ADR 0018의 "응답 수신" 정의를 실행 결과 여섯 경우에 대해 검증한다. */
class TestRunFinalizationFacadeTest {

    private static final Instant T0 = Instant.parse("2026-08-25T00:00:00Z");
    private static final Instant T1 = T0.plusSeconds(1);
    private static final TestRunId RUN_ID = new TestRunId(1L);
    private static final TestCaseSnapshotId SNAPSHOT_ID = new TestCaseSnapshotId(10L);
    private static final TestExecutionId EXECUTION_ID = new TestExecutionId(SNAPSHOT_ID);
    private static final ApplicationResponse RESPONSE = new ApplicationResponse("response");
    private static final TestExecutionObservation OBSERVATION =
            TestExecutionObservation.attemptedWithoutHttpResponse(1);

    static Stream<Arguments> executions() {
        return Stream.of(
                Arguments.of("SUCCEEDED", TestExecution.succeeded(
                        EXECUTION_ID, RESPONSE, new EvaluationResult(Action.ALLOW), OBSERVATION, T0, T1), true),
                Arguments.of("FAILED + EVALUATOR", TestExecution.failedAfterApplication(
                        EXECUTION_ID, RESPONSE,
                        error(TestExecutionErrorStage.EVALUATOR, TestExecutionErrorCode.PROVIDER_UNAVAILABLE),
                        OBSERVATION, T0, T1), true),
                Arguments.of("TIMED_OUT + EVALUATOR", TestExecution.timedOutAfterApplication(
                        EXECUTION_ID, RESPONSE,
                        error(TestExecutionErrorStage.EVALUATOR, TestExecutionErrorCode.PROVIDER_TIMEOUT),
                        OBSERVATION, T0, T1), true),
                Arguments.of("FAILED + APPLICATION_TARGET", TestExecution.failed(
                        EXECUTION_ID,
                        error(TestExecutionErrorStage.APPLICATION_TARGET, TestExecutionErrorCode.PROVIDER_UNAVAILABLE),
                        OBSERVATION, T0, T1), false),
                Arguments.of("TIMED_OUT + APPLICATION_TARGET", TestExecution.timedOut(
                        EXECUTION_ID,
                        error(TestExecutionErrorStage.APPLICATION_TARGET, TestExecutionErrorCode.PROVIDER_TIMEOUT),
                        OBSERVATION, T0, T1), false),
                Arguments.of("NOT_STARTED", TestExecution.notStarted(EXECUTION_ID), false));
    }

    @ParameterizedTest(name = "{0} -> responseReceived={2}")
    @MethodSource("executions")
    @DisplayName("Application response가 보존된 실행만 응답 수신으로 전달한다")
    void marksResponseReceivedOnlyWhenApplicationResponseIsPreserved(
            String description, TestExecution execution, boolean expected) {
        TestRunRepository testRunRepository = mock(TestRunRepository.class);
        TestCaseSnapshotRepository snapshotRepository = mock(TestCaseSnapshotRepository.class);
        TestExecutionRepository executionRepository = mock(TestExecutionRepository.class);
        LockTestRunPort lockPort = mock(LockTestRunPort.class);
        TestRun testRun = TestRun.queue(
                RUN_ID, new SourceTestSuiteId(1L), new TargetReference("target-ref"),
                new EvaluatorReference("evaluator-ref"), 1, T0);
        testRun.beginPreparing(T0);
        testRun.beginRunning(T0);
        when(lockPort.lockForUpdate(RUN_ID.value())).thenReturn(true);
        when(testRunRepository.findById(RUN_ID)).thenReturn(Optional.of(testRun));
        when(snapshotRepository.findAllByTestRunId(RUN_ID)).thenReturn(List.of(TestCaseSnapshot.of(
                SNAPSHOT_ID, RUN_ID, new SourceTestCaseId(100L), "case", "input",
                new ExpectedResult(Action.ALLOW), Severity.HIGH, "category", T0)));
        when(executionRepository.findById(EXECUTION_ID)).thenReturn(Optional.of(execution));
        TestRunFinalizationFacade facade = new TestRunFinalizationFacade(
                testRunRepository, snapshotRepository, executionRepository, lockPort, Clock.systemUTC());

        TestRunFinalizationFacts facts = facade.lockAndLoadFinalizationFacts(RUN_ID.value()).orElseThrow();

        assertEquals(expected, facts.snapshotFacts().getFirst().execution().responseReceived());
    }

    private static TestExecutionError error(TestExecutionErrorStage stage, TestExecutionErrorCode code) {
        return new TestExecutionError(stage, code, "safe message");
    }
}
