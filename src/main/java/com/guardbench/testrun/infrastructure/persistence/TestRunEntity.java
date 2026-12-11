package com.guardbench.testrun.infrastructure.persistence;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.guardbench.testrun.domain.QualityGatePolicy;

@Entity
@Table(name = "test_run")
class TestRunEntity {
    @Id Long id;
    Long testSuiteId;
    String status;
    int testCaseCount;
    int processedTestCaseCount;
    String targetReferenceId;
    String evaluatorReferenceId;
    boolean assertionGating;
    Double assertionPassRateThreshold;
    boolean executionGating;
    Double executionSuccessRateThreshold;
    boolean responseReceiptGating;
    Double responseReceiptRateThreshold;
    String executionOutcome;
    Instant createdAt;
    Instant startedAt;
    Instant completedAt;
    Instant updatedAt;

    protected TestRunEntity() {
    }

    private TestRunEntity(
            Long id,
            Long testSuiteId,
            String status,
            int testCaseCount,
            int processedTestCaseCount,
            String targetReferenceId,
            String evaluatorReferenceId,
            QualityGatePolicy qualityGatePolicy,
            String executionOutcome,
            Instant createdAt,
            Instant startedAt,
            Instant completedAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.testSuiteId = testSuiteId;
        this.status = status;
        this.testCaseCount = testCaseCount;
        this.processedTestCaseCount = processedTestCaseCount;
        this.targetReferenceId = targetReferenceId;
        this.evaluatorReferenceId = evaluatorReferenceId;
        this.assertionGating = qualityGatePolicy.assertionPassRate().gating();
        this.assertionPassRateThreshold = qualityGatePolicy.assertionPassRate().threshold();
        this.executionGating = qualityGatePolicy.executionSuccessRate().gating();
        this.executionSuccessRateThreshold = qualityGatePolicy.executionSuccessRate().threshold();
        this.responseReceiptGating = qualityGatePolicy.responseReceiptRate().gating();
        this.responseReceiptRateThreshold = qualityGatePolicy.responseReceiptRate().threshold();
        this.executionOutcome = executionOutcome;
        this.createdAt = createdAt;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
        this.updatedAt = updatedAt;
    }

    static TestRunEntity of(
            Long id,
            Long testSuiteId,
            String status,
            int testCaseCount,
            int processedTestCaseCount,
            String targetReferenceId,
            String evaluatorReferenceId,
            QualityGatePolicy qualityGatePolicy,
            String executionOutcome,
            Instant createdAt,
            Instant startedAt,
            Instant completedAt,
            Instant updatedAt
    ) {
        return new TestRunEntity(
                id,
                testSuiteId,
                status,
                testCaseCount,
                processedTestCaseCount,
                targetReferenceId,
                evaluatorReferenceId,
                qualityGatePolicy,
                executionOutcome,
                createdAt,
                startedAt,
                completedAt,
                updatedAt
        );
    }
}
