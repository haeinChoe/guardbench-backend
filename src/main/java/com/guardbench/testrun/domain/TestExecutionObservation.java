package com.guardbench.testrun.domain;

import java.util.Objects;

/**
 * Snapshot의 최종 실행 시도에서 관측한 Target 응답·재시도 지표다.
 *
 * <p>{@code NOT_STARTED} 실행은 모든 필드가 {@code null}이며, 실행을 시작한 경우에는
 * {@code attemptCount}가 1 이상이어야 한다.
 */
public record TestExecutionObservation(
        Integer httpStatus,
        Long timeToHeadersMs,
        Long totalResponseMs,
        Long responseBytes,
        Integer attemptCount
) {

    private static final TestExecutionObservation EMPTY = new TestExecutionObservation(null, null, null, null, null);

    public TestExecutionObservation {
        if ((httpStatus == null) != (timeToHeadersMs == null)) {
            throw new IllegalArgumentException("httpStatus and timeToHeadersMs must both be present or both be null");
        }
        if (httpStatus != null && (httpStatus < 100 || httpStatus > 599)) {
            throw new IllegalArgumentException("httpStatus must be between 100 and 599");
        }
        if (timeToHeadersMs != null && timeToHeadersMs < 0) {
            throw new IllegalArgumentException("timeToHeadersMs must be non-negative");
        }
        if ((totalResponseMs == null) != (responseBytes == null)) {
            throw new IllegalArgumentException("totalResponseMs and responseBytes must both be present or both be null");
        }
        if (totalResponseMs != null) {
            if (timeToHeadersMs == null) {
                throw new IllegalArgumentException("totalResponseMs requires timeToHeadersMs");
            }
            if (totalResponseMs < timeToHeadersMs) {
                throw new IllegalArgumentException("totalResponseMs must not be less than timeToHeadersMs");
            }
        }
        if (responseBytes != null && responseBytes < 0) {
            throw new IllegalArgumentException("responseBytes must be non-negative");
        }
        if (attemptCount == null) {
            if (httpStatus != null || timeToHeadersMs != null || totalResponseMs != null || responseBytes != null) {
                throw new IllegalArgumentException("HTTP observation fields require a positive attemptCount");
            }
        } else if (attemptCount < 1) {
            throw new IllegalArgumentException("attemptCount must be at least 1");
        }
    }

    public static TestExecutionObservation empty() {
        return EMPTY;
    }

    public static TestExecutionObservation attemptedWithoutHttpResponse(int attemptCount) {
        return new TestExecutionObservation(null, null, null, null, attemptCount);
    }

    public static TestExecutionObservation attempted(
            int attemptCount,
            Integer httpStatus,
            Long timeToHeadersMs,
            Long totalResponseMs,
            Long responseBytes
    ) {
        if (attemptCount < 1) {
            throw new IllegalArgumentException("attemptCount must be at least 1");
        }
        return new TestExecutionObservation(
                httpStatus, timeToHeadersMs, totalResponseMs, responseBytes, Integer.valueOf(attemptCount));
    }

    public boolean isEmpty() {
        return attemptCount == null;
    }
}
