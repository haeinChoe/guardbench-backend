package com.guardbench.testrun.application.port.out;

/**
 * Application Target 호출의 마지막 HTTP 시도에서 관측한 응답 메타데이터다.
 *
 * <p>응답 헤더를 받지 못하면 {@code httpStatus}와 {@code timeToHeadersMs}는 {@code null}이며,
 * 본문을 끝까지 받지 못했거나 크기 한도를 넘기면 {@code totalResponseMs}와
 * {@code responseBytes}는 {@code null}이다.
 */
public record TargetObservation(
        Integer httpStatus,
        Long timeToHeadersMs,
        Long totalResponseMs,
        Long responseBytes
) {

    private static final TargetObservation EMPTY = new TargetObservation(null, null, null, null);

    public TargetObservation {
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
    }

    public static TargetObservation empty() {
        return EMPTY;
    }

    public static TargetObservation headersOnly(int httpStatus, long timeToHeadersMs) {
        return new TargetObservation(httpStatus, timeToHeadersMs, null, null);
    }

    public static TargetObservation completed(
            int httpStatus,
            long timeToHeadersMs,
            long totalResponseMs,
            long responseBytes
    ) {
        return new TargetObservation(httpStatus, timeToHeadersMs, totalResponseMs, responseBytes);
    }
}
