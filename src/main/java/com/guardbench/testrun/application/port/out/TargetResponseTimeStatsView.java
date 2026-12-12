package com.guardbench.testrun.application.port.out;

public record TargetResponseTimeStatsView(
        long sampleCount,
        Long p50Ms,
        Long p95Ms,
        Long p99Ms,
        Long maxMs
) {
    public TargetResponseTimeStatsView {
        if (sampleCount < 0) {
            throw new IllegalArgumentException("sampleCount must be non-negative");
        }
        boolean hasValues = p50Ms != null || p95Ms != null || p99Ms != null || maxMs != null;
        if (sampleCount == 0 && hasValues) {
            throw new IllegalArgumentException("empty sample must have null percentiles and max");
        }
        if (sampleCount > 0 && (p50Ms == null || p95Ms == null || p99Ms == null || maxMs == null)) {
            throw new IllegalArgumentException("non-empty sample requires p50, p95, p99, and max");
        }
        if (sampleCount > 0 && (p50Ms < 0 || p95Ms < p50Ms || p99Ms < p95Ms || maxMs < p99Ms)) {
            throw new IllegalArgumentException("response time percentiles must be non-decreasing and non-negative");
        }
    }
}
