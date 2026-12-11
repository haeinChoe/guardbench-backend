package com.guardbench.evaluation.application;

import java.util.Objects;

/**
 * 아무것도 실행하지 않은 TestRun의 NOT_EVALUATED Quality Gate를 기록하는 유스케이스 입력이다.
 *
 * <p>ADR 0006에 따라 다른 Context가 Evaluation Domain 타입 없이 호출할 수 있도록 스칼라 값만 가진다.
 */
public record RecordNotEvaluatedQualityGateCommand(
        long testRunId,
        Metric assertionPassRate,
        Metric executionSuccessRate,
        Metric responseReceiptRate
) {

    public RecordNotEvaluatedQualityGateCommand {
        Objects.requireNonNull(assertionPassRate, "assertionPassRate must not be null");
        Objects.requireNonNull(executionSuccessRate, "executionSuccessRate must not be null");
        Objects.requireNonNull(responseReceiptRate, "responseReceiptRate must not be null");
    }

    /**
     * @param gating 판정 반영 여부
     * @param threshold 반영 지표의 기준값, 반영하지 않으면 null
     */
    public record Metric(boolean gating, Double threshold) {
    }
}
