package com.guardbench.testrun.infrastructure.persistence;

import com.guardbench.testrun.domain.Action;
import com.guardbench.testrun.domain.ApplicationResponse;
import com.guardbench.testrun.domain.EvaluationResult;
import com.guardbench.testrun.domain.EvaluatorReference;
import com.guardbench.testrun.domain.ExpectedResult;
import com.guardbench.testrun.domain.Severity;
import com.guardbench.testrun.domain.QualityGatePolicy;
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
import com.guardbench.testrun.domain.TestExecutionStatus;
import com.guardbench.testrun.domain.TestRun;
import com.guardbench.testrun.domain.TestRunExecutionOutcome;
import com.guardbench.testrun.domain.TestRunId;
import com.guardbench.testrun.domain.TestRunStatus;
import com.guardbench.testrun.domain.TestRunTimeline;

final class TestRunPersistenceMapper {
    private TestRunPersistenceMapper() {
    }

    static TestRunEntity toEntity(TestRun source) {
        return TestRunEntity.of(
                source.id().value(),
                source.sourceTestSuiteId().value(),
                source.status().name(),
                source.testCaseCount(),
                source.processedTestCaseCount(),
                source.targetReference().value(),
                source.evaluatorReference().value(),
                source.qualityGatePolicy(),
                source.executionOutcome() == null ? null : source.executionOutcome().name(),
                source.timeline().createdAt(),
                source.timeline().startedAt(),
                source.timeline().completedAt(),
                source.timeline().updatedAt()
        );
    }

    static TestRun toDomain(TestRunEntity source) {
        return TestRun.rehydrate(
                new TestRunId(source.id),
                new SourceTestSuiteId(source.testSuiteId),
                new TargetReference(source.targetReferenceId),
                evaluatorReferenceOf(source),
                new QualityGatePolicy(
                        new QualityGatePolicy.MetricPolicy(
                                source.assertionGating, source.assertionPassRateThreshold),
                        new QualityGatePolicy.MetricPolicy(
                                source.executionGating, source.executionSuccessRateThreshold),
                        new QualityGatePolicy.MetricPolicy(
                                source.responseReceiptGating, source.responseReceiptRateThreshold)),
                source.testCaseCount,
                source.processedTestCaseCount,
                TestRunStatus.valueOf(source.status),
                source.executionOutcome == null ? null : TestRunExecutionOutcome.valueOf(source.executionOutcome),
                new TestRunTimeline(source.createdAt, source.startedAt, source.completedAt, source.updatedAt)
        );
    }

    private static EvaluatorReference evaluatorReferenceOf(TestRunEntity source) {
        if (source.evaluatorReferenceId == null) {
            throw new IllegalStateException("missing TestRun evaluator reference");
        }
        return new EvaluatorReference(source.evaluatorReferenceId);
    }

    static TestCaseSnapshotEntity toEntity(TestCaseSnapshot source) {
        return TestCaseSnapshotEntity.of(
                source.id().value(),
                source.testRunId().value(),
                source.sourceTestCaseId().value(),
                source.name(),
                source.input(),
                source.expectedResult().action().name(),
                source.severity().name(),
                source.category(),
                source.createdAt()
        );
    }

    static TestCaseSnapshot toDomain(TestCaseSnapshotEntity source) {
        return TestCaseSnapshot.of(
                new TestCaseSnapshotId(source.id),
                new TestRunId(source.testRunId),
                new SourceTestCaseId(source.sourceTestCaseId),
                source.name,
                source.input,
                new ExpectedResult(Action.valueOf(source.expectedAction)),
                Severity.valueOf(source.severity),
                source.category,
                source.createdAt
        );
    }

    static TestExecutionEntity toEntity(TestExecution source) {
        TestExecutionObservation observation = source.observation();
        return TestExecutionEntity.of(
                source.id().snapshotId().value(),
                source.status().name(),
                source.applicationResponse() == null ? null : source.applicationResponse().value(),
                source.evaluationResult() == null ? null : source.evaluationResult().action().name(),
                source.error() == null ? null : source.error().stage().name(),
                source.error() == null ? null : source.error().code().name(),
                source.error() == null ? null : source.error().message(),
                observation.httpStatus(),
                observation.timeToHeadersMs(),
                observation.totalResponseMs(),
                observation.responseBytes(),
                observation.attemptCount(),
                source.startedAt(),
                source.completedAt()
        );
    }

    static TestExecution toDomain(TestExecutionEntity source) {
        TestExecutionId id = new TestExecutionId(new TestCaseSnapshotId(source.snapshotId));
        TestExecutionStatus status = TestExecutionStatus.valueOf(source.resultStatus);
        TestExecutionError error = toError(source, status);
        TestExecutionObservation observation = new TestExecutionObservation(
                source.httpStatus,
                source.timeToHeadersMs,
                source.totalResponseMs,
                source.responseBytes,
                source.attemptCount);
        return switch (status) {
            case SUCCEEDED -> TestExecution.succeeded(
                    id,
                    new ApplicationResponse(source.applicationResponse),
                    new EvaluationResult(Action.valueOf(source.evaluatorVerdict)),
                    observation,
                    source.startedAt,
                    source.completedAt);
            case FAILED -> source.applicationResponse != null && error.stage() == TestExecutionErrorStage.EVALUATOR
                    ? TestExecution.failedAfterApplication(
                            id,
                            new ApplicationResponse(source.applicationResponse),
                            error,
                            observation,
                            source.startedAt,
                            source.completedAt)
                    : TestExecution.failed(id, error, observation, source.startedAt, source.completedAt);
            case TIMED_OUT -> source.applicationResponse != null && error.stage() == TestExecutionErrorStage.EVALUATOR
                    ? TestExecution.timedOutAfterApplication(
                            id,
                            new ApplicationResponse(source.applicationResponse),
                            error,
                            observation,
                            source.startedAt,
                            source.completedAt)
                    : TestExecution.timedOut(id, error, observation, source.startedAt, source.completedAt);
            case NOT_STARTED -> TestExecution.notStarted(id);
        };
    }

    private static TestExecutionError toError(TestExecutionEntity source, TestExecutionStatus status) {
        if (source.errorCode == null) {
            if (status == TestExecutionStatus.FAILED || status == TestExecutionStatus.TIMED_OUT) {
                throw new IllegalStateException("Persisted " + status
                        + " execution requires an error code (snapshot_id=" + source.snapshotId + ")");
            }
            return null;
        }

        TestExecutionErrorCode code;
        try {
            code = TestExecutionErrorCode.valueOf(source.errorCode);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Persisted test execution has unknown error code '"
                    + source.errorCode + "' (snapshot_id=" + source.snapshotId + ")", exception);
        }

        return new TestExecutionError(
                TestExecutionErrorStage.valueOf(source.errorStage),
                code,
                source.errorMessage);
    }

}
