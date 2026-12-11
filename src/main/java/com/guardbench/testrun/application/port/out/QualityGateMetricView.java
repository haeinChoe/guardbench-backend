package com.guardbench.testrun.application.port.out;

/**
 * 저장된 단일 지표다. {@code value}는 측정할 수 없으면 null, {@code threshold}는 반영하지 않으면 null,
 * {@code passed}는 반영 지표이고 값이 있을 때만 존재한다.
 */
public record QualityGateMetricView(
        Double value,
        boolean gating,
        Double threshold,
        Boolean passed) {

    public QualityGateMetricView {
        if (!isNullOrRate(value) || !isNullOrRate(threshold)
                || gating != (threshold != null)
                || (passed != null) != (gating && value != null)) {
            throw new IllegalArgumentException("invalid Quality Gate metric evidence");
        }
    }

    private static boolean isNullOrRate(Double rate) {
        return rate == null || Double.isFinite(rate) && rate >= 0.0 && rate <= 1.0;
    }
}
