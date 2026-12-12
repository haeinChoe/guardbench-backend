package com.guardbench.testrun.application;

import java.util.Objects;

import com.guardbench.testrun.application.port.out.TargetObservation;
import com.guardbench.testrun.domain.ApplicationResponse;
import com.guardbench.testrun.domain.TestExecutionError;

public record TargetExecutionNormalization(
        ApplicationResponse applicationResponse,
        TestExecutionError error,
        TargetObservation observation
) {

    public TargetExecutionNormalization {
        if ((applicationResponse == null) == (error == null)) {
            throw new IllegalArgumentException("normalization must contain exactly one result or error");
        }
        observation = observation == null ? TargetObservation.empty() : observation;
    }

    public static TargetExecutionNormalization succeeded(
            ApplicationResponse applicationResponse,
            TargetObservation observation
    ) {
        return new TargetExecutionNormalization(
                Objects.requireNonNull(applicationResponse), null, Objects.requireNonNull(observation));
    }

    public static TargetExecutionNormalization failed(
            TestExecutionError error,
            TargetObservation observation
    ) {
        return new TargetExecutionNormalization(
                null, Objects.requireNonNull(error), Objects.requireNonNull(observation));
    }

    public boolean isSuccess() {
        return applicationResponse != null;
    }
}
