package com.guardbench.testrun.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * TestRun에 저장된 Snapshot별 Target 관측 값을 집계한 요약이다. Quality Gate 판정과 별도이며,
 * 실행 중인 Run이면 지금까지 끝난 Snapshot만으로 계산한다.
 */
public record TargetObservationSummary(
        ResponseTimeStats responseTimeMs,
        long timeoutCount,
        List<HttpStatusCount> httpStatusCounts,
        long noHeaderCount
) {

    public TargetObservationSummary {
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

    public static TargetObservationSummary empty() {
        return new TargetObservationSummary(
                new ResponseTimeStats(0L, null, null, null, null),
                0L,
                List.of(),
                0L);
    }

    public static TargetObservationSummary from(Collection<Sample> samples) {
        Objects.requireNonNull(samples, "samples must not be null");

        List<Long> responseTimes = new ArrayList<>();
        Map<Integer, Long> statusCounts = new TreeMap<>();
        long timeouts = 0L;
        long missingHeaders = 0L;

        for (Sample sample : samples) {
            Objects.requireNonNull(sample, "sample must not be null");
            if (sample.status() == TestExecutionStatus.NOT_STARTED) {
                continue;
            }
            if (sample.status() == TestExecutionStatus.TIMED_OUT
                    && sample.errorStage() == TestExecutionErrorStage.APPLICATION_TARGET) {
                timeouts++;
            }
            if (sample.httpStatus() != null) {
                statusCounts.merge(sample.httpStatus(), 1L, Long::sum);
            } else {
                missingHeaders++;
            }
            if (sample.totalResponseMs() != null) {
                responseTimes.add(sample.totalResponseMs());
            }
        }

        ResponseTimeStats stats = computeResponseTimeStats(responseTimes);
        List<HttpStatusCount> counts = statusCounts.entrySet().stream()
                .map(entry -> new HttpStatusCount(entry.getKey(), entry.getValue()))
                .toList();
        return new TargetObservationSummary(stats, timeouts, counts, missingHeaders);
    }

    private static ResponseTimeStats computeResponseTimeStats(List<Long> responseTimes) {
        if (responseTimes.isEmpty()) {
            return new ResponseTimeStats(0L, null, null, null, null);
        }
        Collections.sort(responseTimes);
        long count = responseTimes.size();
        return new ResponseTimeStats(
                count,
                nearestRank(responseTimes, 50),
                nearestRank(responseTimes, 95),
                nearestRank(responseTimes, 99),
                responseTimes.get(responseTimes.size() - 1));
    }

    private static long nearestRank(List<Long> sortedValues, int percentile) {
        long size = sortedValues.size();
        int oneBasedRank = (int) (((long) percentile * size + 99L) / 100L);
        return sortedValues.get(oneBasedRank - 1);
    }

    public record Sample(
            TestExecutionStatus status,
            TestExecutionErrorStage errorStage,
            Integer httpStatus,
            Long totalResponseMs
    ) {
        public Sample {
            Objects.requireNonNull(status, "status must not be null");
            if (httpStatus != null && (httpStatus < 100 || httpStatus > 599)) {
                throw new IllegalArgumentException("httpStatus must be between 100 and 599");
            }
            if (totalResponseMs != null && totalResponseMs < 0) {
                throw new IllegalArgumentException("totalResponseMs must be non-negative");
            }
        }
    }

    public record ResponseTimeStats(
            long sampleCount,
            Long p50Ms,
            Long p95Ms,
            Long p99Ms,
            Long maxMs
    ) {
        public ResponseTimeStats {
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

    public record HttpStatusCount(int httpStatus, long count) {
        public HttpStatusCount {
            if (httpStatus < 100 || httpStatus > 599) {
                throw new IllegalArgumentException("httpStatus must be between 100 and 599");
            }
            if (count < 1) {
                throw new IllegalArgumentException("count must be positive");
            }
        }
    }
}
