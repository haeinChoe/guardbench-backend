package com.guardbench.testrun.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TestExecutionTest {

    private static final Instant STARTED_AT = Instant.parse("2026-08-25T00:00:00Z");
    private static final Instant COMPLETED_AT = Instant.parse("2026-08-25T00:00:01Z");
    private static final TestExecutionObservation DEFAULT_OBSERVATION =
            TestExecutionObservation.attempted(1, 200, 10L, 25L, 64L);

    @Test
    @DisplayName("SUCCEEDED 실행은 Application response, Evaluator verdict, 관측 값과 lifecycle 시각을 가진다")
    void succeededExecutionContainsApplicationAndEvaluationResults() {
        TestExecution execution = TestExecution.succeeded(
                executionId(),
                new ApplicationResponse("natural language response"),
                new EvaluationResult(Action.ALLOW),
                DEFAULT_OBSERVATION,
                STARTED_AT,
                COMPLETED_AT
        );

        assertEquals(TestExecutionStatus.SUCCEEDED, execution.status());
        assertEquals(new ApplicationResponse("natural language response"), execution.applicationResponse());
        assertEquals(new EvaluationResult(Action.ALLOW), execution.evaluationResult());
        assertEquals(DEFAULT_OBSERVATION, execution.observation());
        assertNull(execution.error());
        assertEquals(STARTED_AT, execution.startedAt());
        assertEquals(COMPLETED_AT, execution.completedAt());
    }

    @Test
    @DisplayName("FAILED 실행은 허용된 오류 code, 관측 값과 외부 공개용으로 가공된 detail만 가진다")
    void failedExecutionContainsOnlySafeError() {
        TestExecutionError error = new TestExecutionError(
                TestExecutionErrorStage.APPLICATION_TARGET,
                TestExecutionErrorCode.PROVIDER_UNAVAILABLE,
                "Provider is temporarily unavailable."
        );
        TestExecutionObservation observation = TestExecutionObservation.attempted(2, 503, 12L, 18L, 32L);

        TestExecution execution = TestExecution.failed(
                executionId(),
                error,
                observation,
                STARTED_AT,
                COMPLETED_AT
        );

        assertEquals(TestExecutionStatus.FAILED, execution.status());
        assertNull(execution.evaluationResult());
        assertEquals(error, execution.error());
        assertEquals(observation, execution.observation());
        assertEquals(STARTED_AT, execution.startedAt());
        assertEquals(COMPLETED_AT, execution.completedAt());
    }

    @Test
    @DisplayName("TIMED_OUT 실행은 PROVIDER_TIMEOUT 오류를 요구한다")
    void timedOutExecutionRequiresProviderTimeoutError() {
        TestExecutionError wrongError = new TestExecutionError(
                TestExecutionErrorStage.APPLICATION_TARGET,
                TestExecutionErrorCode.PROVIDER_UNAVAILABLE,
                "Provider is temporarily unavailable."
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> TestExecution.timedOut(
                        executionId(),
                        wrongError,
                        TestExecutionObservation.attemptedWithoutHttpResponse(1),
                        STARTED_AT,
                        COMPLETED_AT
                )
        );
    }

    @Test
    @DisplayName("terminal 실행은 Application Clock 시작과 종료 시각을 모두 요구한다")
    void rejectsTerminalExecutionWithoutApplicationTimeline() {
        assertThrows(
                NullPointerException.class,
                () -> TestExecution.succeeded(
                        executionId(),
                        new ApplicationResponse("response"),
                        new EvaluationResult(Action.ALLOW),
                        DEFAULT_OBSERVATION,
                        null,
                        COMPLETED_AT
                )
        );
    }

    @Test
    @DisplayName("종료 시각이 시작 시각보다 앞선 terminal 실행은 생성할 수 없다")
    void rejectsTerminalExecutionCompletedBeforeStarted() {
        assertThrows(
                IllegalArgumentException.class,
                () -> TestExecution.failed(
                        executionId(),
                        new TestExecutionError(TestExecutionErrorStage.APPLICATION_TARGET,
                                TestExecutionErrorCode.PROVIDER_UNAVAILABLE, "Provider is unavailable."),
                        TestExecutionObservation.attemptedWithoutHttpResponse(1),
                        COMPLETED_AT,
                        STARTED_AT
                )
        );
    }

    @Test
    @DisplayName("terminal 실행은 attemptCount가 비어 있는 empty 관측 값을 허용하지 않는다")
    void rejectsStartedExecutionWithEmptyObservation() {
        assertThrows(
                IllegalArgumentException.class,
                () -> TestExecution.succeeded(
                        executionId(),
                        new ApplicationResponse("response"),
                        new EvaluationResult(Action.ALLOW),
                        TestExecutionObservation.empty(),
                        STARTED_AT,
                        COMPLETED_AT
                )
        );
    }

    @Test
    @DisplayName("NOT_STARTED 실행은 Application response, verdict, 오류, 관측 값과 lifecycle 시각을 가지지 않는다")
    void notStartedExecutionContainsNeitherResultErrorNorTimeline() {
        TestExecution execution = TestExecution.notStarted(executionId());

        assertEquals(TestExecutionStatus.NOT_STARTED, execution.status());
        assertNull(execution.applicationResponse());
        assertNull(execution.evaluationResult());
        assertNull(execution.error());
        assertEquals(TestExecutionObservation.empty(), execution.observation());
        assertNull(execution.startedAt());
        assertNull(execution.completedAt());
    }

    private static TestExecutionId executionId() {
        return new TestExecutionId(new TestCaseSnapshotId(1));
    }
}
