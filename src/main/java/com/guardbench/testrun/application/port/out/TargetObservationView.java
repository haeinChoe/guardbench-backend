package com.guardbench.testrun.application.port.out;

/**
 * 저장된 Snapshot 실행의 Target 관측 값 조회 View다.
 */
public record TargetObservationView(
        Integer httpStatus,
        Long timeToHeadersMs,
        Long totalResponseMs,
        Long responseBytes,
        Integer attemptCount
) {

    private static final TargetObservationView EMPTY = new TargetObservationView(null, null, null, null, null);

    public TargetObservationView {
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

    public static TargetObservationView empty() {
        return EMPTY;
    }

    public static TargetObservationView attemptedWithoutHttpResponse(int attemptCount) {
        return new TargetObservationView(null, null, null, null, attemptCount);
    }

    public boolean isEmpty() {
        return attemptCount == null;
    }
}
