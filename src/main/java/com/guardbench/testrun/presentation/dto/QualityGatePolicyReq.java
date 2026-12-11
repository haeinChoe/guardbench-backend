package com.guardbench.testrun.presentation.dto;

import java.util.stream.Stream;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

import com.guardbench.testrun.domain.QualityGatePolicy;

/** 정책을 보내면 세 지표를 모두 적어야 하며 반영하는 지표는 최소 1개다. */
public record QualityGatePolicyReq(
        @NotNull(message = "assertionPassRate는 필수입니다.") @Valid
        QualityGateMetricPolicyReq assertionPassRate,
        @NotNull(message = "executionSuccessRate는 필수입니다.") @Valid
        QualityGateMetricPolicyReq executionSuccessRate,
        @NotNull(message = "responseReceiptRate는 필수입니다.") @Valid
        QualityGateMetricPolicyReq responseReceiptRate) {

    /**
     * 누락된 지표나 gating은 해당 필드의 필수 검증이 보고하므로 여기서는 통과시킨다.
     * private으로 두어 JSON 속성이 되지 않게 한다. 같은 이름의 요청 필드는 알 수 없는 필드로 거부된다.
     */
    @AssertTrue(message = "판정에 반영하는 지표(gating=true)가 최소 1개 있어야 합니다.")
    private boolean isGatingMetricPresent() {
        return Stream.of(assertionPassRate, executionSuccessRate, responseReceiptRate)
                .anyMatch(metric -> metric == null || metric.gating() == null || metric.gating());
    }

    QualityGatePolicy toDomain() {
        return new QualityGatePolicy(
                assertionPassRate.toDomain(),
                executionSuccessRate.toDomain(),
                responseReceiptRate.toDomain());
    }
}
