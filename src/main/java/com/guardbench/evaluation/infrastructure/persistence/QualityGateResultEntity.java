package com.guardbench.evaluation.infrastructure.persistence;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.guardbench.evaluation.domain.QualityGateMetric;
import com.guardbench.evaluation.domain.QualityGateMetrics;

@Entity
@Table(name = "quality_gate_result")
class QualityGateResultEntity {
    @Id long testRunId;
    String gateStatus;
    Double assertionPassRate;
    boolean assertionGating;
    Double assertionPassRateThreshold;
    Boolean assertionPassed;
    Double executionSuccessRate;
    boolean executionGating;
    Double executionSuccessRateThreshold;
    Boolean executionPassed;
    Double responseReceiptRate;
    boolean responseReceiptGating;
    Double responseReceiptRateThreshold;
    Boolean responseReceiptPassed;
    Instant createdAt;

    protected QualityGateResultEntity() {
    }

    private QualityGateResultEntity(
            long testRunId,
            String gateStatus,
            QualityGateMetrics metrics,
            Instant createdAt) {
        this.testRunId = testRunId;
        this.gateStatus = gateStatus;

        QualityGateMetric assertion = metrics.assertionPassRate();
        this.assertionPassRate = assertion.value();
        this.assertionGating = assertion.gating();
        this.assertionPassRateThreshold = assertion.threshold();
        this.assertionPassed = assertion.passed();

        QualityGateMetric execution = metrics.executionSuccessRate();
        this.executionSuccessRate = execution.value();
        this.executionGating = execution.gating();
        this.executionSuccessRateThreshold = execution.threshold();
        this.executionPassed = execution.passed();

        QualityGateMetric responseReceipt = metrics.responseReceiptRate();
        this.responseReceiptRate = responseReceipt.value();
        this.responseReceiptGating = responseReceipt.gating();
        this.responseReceiptRateThreshold = responseReceipt.threshold();
        this.responseReceiptPassed = responseReceipt.passed();

        this.createdAt = createdAt;
    }

    static QualityGateResultEntity of(
            long testRunId,
            String gateStatus,
            QualityGateMetrics metrics,
            Instant createdAt) {
        return new QualityGateResultEntity(testRunId, gateStatus, metrics, createdAt);
    }
}
