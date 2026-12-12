package com.guardbench.testrun.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TestExecutionObservationTest {

    @Test
    @DisplayName("empty 관측 값은 모든 필드가 null이고 isEmpty가 true다")
    void emptyObservationHasAllNullFields() {
        TestExecutionObservation empty = TestExecutionObservation.empty();

        assertTrue(empty.isEmpty());
    }

    @Test
    @DisplayName("시도한 실행 관측 값은 attemptCount가 1 이상이고 일관된 HTTP 관측 값을 가진다")
    void acceptsValidAttemptedObservation() {
        TestExecutionObservation observation = TestExecutionObservation.attempted(
                2, 200, 12L, 35L, 256L);

        assertFalse(observation.isEmpty());
        assertEquals(2, observation.attemptCount());
        assertEquals(200, observation.httpStatus());
        assertEquals(12L, observation.timeToHeadersMs());
        assertEquals(35L, observation.totalResponseMs());
        assertEquals(256L, observation.responseBytes());
    }

    @Test
    @DisplayName("attemptCount가 0 이하이거나 쌍이 맞지 않는 관측 값은 거부한다")
    void rejectsInvalidObservationCombinations() {
        assertThrows(IllegalArgumentException.class,
                () -> TestExecutionObservation.attempted(0, 200, 10L, 20L, 100L));
        assertThrows(IllegalArgumentException.class,
                () -> new TestExecutionObservation(200, 10L, null, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> TestExecutionObservation.attempted(1, 200, null, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> TestExecutionObservation.attempted(1, 200, 30L, 20L, 100L));
        assertThrows(IllegalArgumentException.class,
                () -> TestExecutionObservation.attempted(1, 200, 10L, 20L, null));
    }
}
