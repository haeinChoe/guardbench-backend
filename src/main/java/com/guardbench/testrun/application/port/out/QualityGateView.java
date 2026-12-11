package com.guardbench.testrun.application.port.out;

import java.util.Objects;

public record QualityGateView(String statusCode, QualityGateMetricsView metrics) {
    public QualityGateView {
        TestRunListCriteria.validateQualityGateStatusCode(statusCode);
        Objects.requireNonNull(metrics, "Quality Gate metrics must not be null");
    }
}
