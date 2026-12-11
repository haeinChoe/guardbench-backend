package com.guardbench.testrun.application.port.out;

import java.util.Objects;

public record QualityGateMetricsView(
        QualityGateMetricView assertionPassRate,
        QualityGateMetricView executionSuccessRate,
        QualityGateMetricView responseReceiptRate) {

    public QualityGateMetricsView {
        Objects.requireNonNull(assertionPassRate, "assertionPassRate metric must not be null");
        Objects.requireNonNull(executionSuccessRate, "executionSuccessRate metric must not be null");
        Objects.requireNonNull(responseReceiptRate, "responseReceiptRate metric must not be null");
    }
}
