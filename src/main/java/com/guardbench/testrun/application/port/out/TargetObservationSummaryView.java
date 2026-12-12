package com.guardbench.testrun.application.port.out;

import java.util.List;
import java.util.Objects;

public record TargetObservationSummaryView(
        TargetResponseTimeStatsView responseTimeMs,
        long timeoutCount,
        List<TargetHttpStatusCountView> httpStatusCounts,
        long noHeaderCount
) {
    public TargetObservationSummaryView {
        Objects.requireNonNull(responseTimeMs, "responseTimeMs must not be null");
        if (timeoutCount < 0) {
            throw new IllegalArgumentException("timeoutCount must be non-negative");
        }
        Objects.requireNonNull(httpStatusCounts, "httpStatusCounts must not be null");
        httpStatusCounts = List.copyOf(httpStatusCounts);
        if (noHeaderCount < 0) {
            throw new IllegalArgumentException("noHeaderCount must be non-negative");
        }
    }

    public static TargetObservationSummaryView empty() {
        return new TargetObservationSummaryView(
                new TargetResponseTimeStatsView(0L, null, null, null, null),
                0L,
                List.of(),
                0L);
    }
}
