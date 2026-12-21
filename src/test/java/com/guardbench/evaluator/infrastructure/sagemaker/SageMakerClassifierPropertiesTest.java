package com.guardbench.evaluator.infrastructure.sagemaker;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SageMakerClassifierProperties}가 {@code endpointName} 설정 여부를 올바르게 판정하는지 검증한다.
 */
class SageMakerClassifierPropertiesTest {

    private static final String ENDPOINT_NAME = "test-endpoint";

    @Test
    @DisplayName("endpoint-name이 설정되면 설정된 것으로 판정한다")
    void configuredEndpointNameIsConfigured() {
        SageMakerClassifierProperties properties = new SageMakerClassifierProperties(ENDPOINT_NAME);

        assertTrue(properties.isConfigured());
    }

    @Test
    @DisplayName("endpoint-name이 비어 있으면 설정되지 않은 것으로 판정한다")
    void blankEndpointNameIsNotConfigured() {
        SageMakerClassifierProperties properties = new SageMakerClassifierProperties(null);

        assertFalse(properties.isConfigured());
    }
}
