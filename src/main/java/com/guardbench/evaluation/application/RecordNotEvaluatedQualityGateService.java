package com.guardbench.evaluation.application;

import java.time.Clock;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.guardbench.evaluation.domain.QualityGateCriteria;
import com.guardbench.evaluation.domain.QualityGateCriterion;
import com.guardbench.evaluation.domain.QualityGateResult;
import com.guardbench.evaluation.domain.TestRunEvaluationReference;
import com.guardbench.evaluation.domain.repository.QualityGateResultRepository;

/**
 * 다른 Context가 Evaluation Domain/Repository를 직접 참조하지 않고
 * NOT_EVALUATED Quality Gate 결과를 멱등하게 기록할 수 있게 하는 Application API다.
 *
 * <p>ADR 0018: 대상 준비 실패로 아무것도 실행하지 않은 Run에만 사용하며 모든 지표 값을 비워 둔다.
 */
@Service
public class RecordNotEvaluatedQualityGateService {

    private final QualityGateResultRepository qualityGateResultRepository;
    private final Clock clock;

    public RecordNotEvaluatedQualityGateService(
            QualityGateResultRepository qualityGateResultRepository,
            Clock clock
    ) {
        this.qualityGateResultRepository = Objects.requireNonNull(qualityGateResultRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public void record(RecordNotEvaluatedQualityGateCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        TestRunEvaluationReference reference = new TestRunEvaluationReference(command.testRunId());
        if (qualityGateResultRepository.findById(reference).isPresent()) {
            return;
        }

        QualityGateCriteria criteria = new QualityGateCriteria(
                toCriterion(command.assertionPassRate()),
                toCriterion(command.executionSuccessRate()),
                toCriterion(command.responseReceiptRate()));
        qualityGateResultRepository.save(QualityGateResult.notExecuted(reference, criteria, clock.instant()));
    }

    private static QualityGateCriterion toCriterion(RecordNotEvaluatedQualityGateCommand.Metric metric) {
        return new QualityGateCriterion(metric.gating(), metric.threshold());
    }
}
