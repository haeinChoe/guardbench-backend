package com.guardbench.testrun.infrastructure.integration.evaluation;

import org.springframework.stereotype.Component;

import com.guardbench.evaluation.application.RecordNotEvaluatedQualityGateCommand;
import com.guardbench.evaluation.application.RecordNotEvaluatedQualityGateService;
import com.guardbench.testrun.application.port.out.SaveNotEvaluatedQualityGatePort;
import com.guardbench.testrun.domain.QualityGatePolicy;

/**
 * TestRun Context의 consumer-owned Port를 Evaluation Application 경계에 연결한다.
 */
@Component
class EvaluationQualityGateIntegrationAdapter implements SaveNotEvaluatedQualityGatePort {

    private final RecordNotEvaluatedQualityGateService qualityGateService;

    EvaluationQualityGateIntegrationAdapter(RecordNotEvaluatedQualityGateService qualityGateService) {
        this.qualityGateService = qualityGateService;
    }

    @Override
    public void saveNotEvaluated(long testRunId, QualityGatePolicy policy) {
        qualityGateService.record(new RecordNotEvaluatedQualityGateCommand(
                testRunId,
                toMetric(policy.assertionPassRate()),
                toMetric(policy.executionSuccessRate()),
                toMetric(policy.responseReceiptRate())));
    }

    private static RecordNotEvaluatedQualityGateCommand.Metric toMetric(QualityGatePolicy.MetricPolicy source) {
        return new RecordNotEvaluatedQualityGateCommand.Metric(source.gating(), source.threshold());
    }
}
