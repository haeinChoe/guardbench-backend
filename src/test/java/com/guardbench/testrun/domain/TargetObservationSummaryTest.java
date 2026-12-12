package com.guardbench.testrun.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TargetObservationSummaryTest {

    @Test
    @DisplayName("표본이 0건이면 분위수와 최대는 null이고 모든 건수는 0이다")
    void returnsNullStatsWhenNoSamples() {
        TargetObservationSummary summary = TargetObservationSummary.from(List.of());

        assertEquals(0L, summary.responseTimeMs().sampleCount());
        assertNull(summary.responseTimeMs().p50Ms());
        assertNull(summary.responseTimeMs().p95Ms());
        assertNull(summary.responseTimeMs().p99Ms());
        assertNull(summary.responseTimeMs().maxMs());
        assertEquals(0L, summary.timeoutCount());
        assertEquals(List.of(), summary.httpStatusCounts());
        assertEquals(0L, summary.noHeaderCount());
    }

    @Test
    @DisplayName("표본이 1건이면 p50, p95, p99, 최대가 모두 같은 실제 관측값이다")
    void returnsSingleSampleForAllPercentiles() {
        TargetObservationSummary summary = TargetObservationSummary.from(List.of(
                new TargetObservationSummary.Sample(TestExecutionStatus.SUCCEEDED, null, 200, 42L)));

        assertEquals(1L, summary.responseTimeMs().sampleCount());
        assertEquals(42L, summary.responseTimeMs().p50Ms());
        assertEquals(42L, summary.responseTimeMs().p95Ms());
        assertEquals(42L, summary.responseTimeMs().p99Ms());
        assertEquals(42L, summary.responseTimeMs().maxMs());
        assertEquals(List.of(new TargetObservationSummary.HttpStatusCount(200, 1L)), summary.httpStatusCounts());
        assertEquals(0L, summary.noHeaderCount());
    }

    @Test
    @DisplayName("nearest-rank 분위수는 정렬 후 ceil(P * N / 100) 위치의 실제 관측값을 반환한다")
    void computesNearestRankPercentilesAcrossBoundaries() {
        TargetObservationSummary n20 = summaryForTimes(1L, 20L);
        assertEquals(20L, n20.responseTimeMs().sampleCount());
        assertEquals(10L, n20.responseTimeMs().p50Ms());
        assertEquals(19L, n20.responseTimeMs().p95Ms());
        assertEquals(20L, n20.responseTimeMs().p99Ms());
        assertEquals(20L, n20.responseTimeMs().maxMs());

        TargetObservationSummary n21 = summaryForTimes(1L, 21L);
        assertEquals(21L, n21.responseTimeMs().sampleCount());
        assertEquals(11L, n21.responseTimeMs().p50Ms());
        assertEquals(20L, n21.responseTimeMs().p95Ms());
        assertEquals(21L, n21.responseTimeMs().p99Ms());
        assertEquals(21L, n21.responseTimeMs().maxMs());

        TargetObservationSummary n100 = summaryForTimes(1L, 100L);
        assertEquals(50L, n100.responseTimeMs().p50Ms());
        assertEquals(95L, n100.responseTimeMs().p95Ms());
        assertEquals(99L, n100.responseTimeMs().p99Ms());
        assertEquals(100L, n100.responseTimeMs().maxMs());

        TargetObservationSummary n101 = summaryForTimes(1L, 101L);
        assertEquals(51L, n101.responseTimeMs().p50Ms());
        assertEquals(96L, n101.responseTimeMs().p95Ms());
        assertEquals(100L, n101.responseTimeMs().p99Ms());
        assertEquals(101L, n101.responseTimeMs().maxMs());
    }

    @Test
    @DisplayName("한도 초과 표본은 응답 시간 분포에서 제외하고 건수로 집계하며 httpStatus 분포와 미수신 건수를 계산한다")
    void excludesTimeoutsAndAggregatesStatusAndMissingHeaders() {
        List<TargetObservationSummary.Sample> samples = List.of(
                // 정상 200 (100ms)
                new TargetObservationSummary.Sample(TestExecutionStatus.SUCCEEDED, null, 200, 100L),
                // Evaluator timeout이지만 Target 본문은 완료됨 (200ms) -> 분포 포함, timeoutCount 제외
                new TargetObservationSummary.Sample(
                        TestExecutionStatus.TIMED_OUT, TestExecutionErrorStage.EVALUATOR, 200, 200L),
                // 500 실패이지만 본문 수신 완료 (300ms) -> 분포 포함
                new TargetObservationSummary.Sample(
                        TestExecutionStatus.FAILED, TestExecutionErrorStage.APPLICATION_TARGET, 500, 300L),
                // 본문 중 한도 초과 -> 헤더 200 기록, totalResponseMs 없음, timeoutCount=1
                new TargetObservationSummary.Sample(
                        TestExecutionStatus.TIMED_OUT, TestExecutionErrorStage.APPLICATION_TARGET, 200, null),
                // 헤더 전 한도 초과 -> 헤더 없음, timeoutCount=2
                new TargetObservationSummary.Sample(
                        TestExecutionStatus.TIMED_OUT, TestExecutionErrorStage.APPLICATION_TARGET, null, null),
                // 연결 실패 -> 헤더 없음, timeoutCount 아님
                new TargetObservationSummary.Sample(
                        TestExecutionStatus.FAILED, TestExecutionErrorStage.APPLICATION_TARGET, null, null),
                // 크기 한도 초과 -> 헤더 200 기록, 본문 없음
                new TargetObservationSummary.Sample(
                        TestExecutionStatus.FAILED, TestExecutionErrorStage.APPLICATION_TARGET, 200, null),
                // NOT_STARTED -> 집계 대상 제외
                new TargetObservationSummary.Sample(TestExecutionStatus.NOT_STARTED, null, null, null));

        TargetObservationSummary summary = TargetObservationSummary.from(samples);

        assertEquals(3L, summary.responseTimeMs().sampleCount());
        assertEquals(200L, summary.responseTimeMs().p50Ms());
        assertEquals(300L, summary.responseTimeMs().p95Ms());
        assertEquals(300L, summary.responseTimeMs().p99Ms());
        assertEquals(300L, summary.responseTimeMs().maxMs());
        assertEquals(2L, summary.timeoutCount());
        assertEquals(List.of(
                new TargetObservationSummary.HttpStatusCount(200, 4L),
                new TargetObservationSummary.HttpStatusCount(500, 1L)), summary.httpStatusCounts());
        assertEquals(2L, summary.noHeaderCount());
    }

    private static TargetObservationSummary summaryForTimes(long fromInclusive, long toInclusive) {
        List<TargetObservationSummary.Sample> samples = new ArrayList<>();
        for (long ms = fromInclusive; ms <= toInclusive; ms++) {
            samples.add(new TargetObservationSummary.Sample(TestExecutionStatus.SUCCEEDED, null, 200, ms));
        }
        Collections.reverse(samples);
        return TargetObservationSummary.from(samples);
    }
}
