package com.guardbench.evaluator.infrastructure.sagemaker;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * SageMaker Response Behavior Classifier의 endpoint 설정이다.
 *
 * <p>{@code endpointName}이 비어 있으면 애플리케이션은 기동하지만 Worker가 classifier를 호출할 때
 * {@code EVALUATOR_CONFIGURATION_INVALID}로 실패한다.
 */
@ConfigurationProperties(prefix = "guardbench.sagemaker.classifier")
record SageMakerClassifierProperties(String endpointName) {

    static final String UNCONFIGURED_ENDPOINT_NAME = "UNCONFIGURED";

    SageMakerClassifierProperties {
        if (endpointName == null || endpointName.isBlank()) {
            endpointName = UNCONFIGURED_ENDPOINT_NAME;
        }
    }

    boolean isConfigured() {
        return !UNCONFIGURED_ENDPOINT_NAME.equals(endpointName);
    }
}
