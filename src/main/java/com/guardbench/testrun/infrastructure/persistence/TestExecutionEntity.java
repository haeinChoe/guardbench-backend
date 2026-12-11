package com.guardbench.testrun.infrastructure.persistence;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "test_execution")
class TestExecutionEntity {
    @Id Long snapshotId;
    String resultStatus;
    String applicationResponse;
    String evaluatorVerdict;
    String errorStage;
    String errorCode;
    String errorMessage;
    Integer httpStatus;
    Long timeToHeadersMs;
    Long totalResponseMs;
    Long responseBytes;
    Integer attemptCount;
    Instant startedAt;
    Instant completedAt;

    protected TestExecutionEntity() {
    }

    private TestExecutionEntity(
            Long snapshotId,
            String resultStatus,
            String applicationResponse,
            String evaluatorVerdict,
            String errorStage,
            String errorCode,
            String errorMessage,
            Integer httpStatus,
            Long timeToHeadersMs,
            Long totalResponseMs,
            Long responseBytes,
            Integer attemptCount,
            Instant startedAt,
            Instant completedAt
    ) {
        this.snapshotId = snapshotId;
        this.resultStatus = resultStatus;
        this.applicationResponse = applicationResponse;
        this.evaluatorVerdict = evaluatorVerdict;
        this.errorStage = errorStage;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.httpStatus = httpStatus;
        this.timeToHeadersMs = timeToHeadersMs;
        this.totalResponseMs = totalResponseMs;
        this.responseBytes = responseBytes;
        this.attemptCount = attemptCount;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
    }

    static TestExecutionEntity of(
            Long snapshotId,
            String resultStatus,
            String applicationResponse,
            String evaluatorVerdict,
            String errorStage,
            String errorCode,
            String errorMessage,
            Integer httpStatus,
            Long timeToHeadersMs,
            Long totalResponseMs,
            Long responseBytes,
            Integer attemptCount,
            Instant startedAt,
            Instant completedAt
    ) {
        return new TestExecutionEntity(
                snapshotId,
                resultStatus,
                applicationResponse,
                evaluatorVerdict,
                errorStage,
                errorCode,
                errorMessage,
                httpStatus,
                timeToHeadersMs,
                totalResponseMs,
                responseBytes,
                attemptCount,
                startedAt,
                completedAt);
    }
}
