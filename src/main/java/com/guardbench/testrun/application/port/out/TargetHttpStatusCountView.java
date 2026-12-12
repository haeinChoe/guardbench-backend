package com.guardbench.testrun.application.port.out;

public record TargetHttpStatusCountView(int httpStatus, long count) {
    public TargetHttpStatusCountView {
        if (httpStatus < 100 || httpStatus > 599) {
            throw new IllegalArgumentException("httpStatus must be between 100 and 599");
        }
        if (count < 1) {
            throw new IllegalArgumentException("count must be positive");
        }
    }
}
