package com.guardbench.testrun.presentation.validation;

import java.util.List;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import com.guardbench.testrun.domain.QualityGatePolicy.Metric;
import com.guardbench.testrun.domain.QualityGatePolicy.MetricViolation;
import com.guardbench.testrun.domain.QualityGatePolicy.MetricViolationReason;
import com.guardbench.testrun.domain.QualityGatePolicy.NoGatingMetricViolation;
import com.guardbench.testrun.domain.QualityGatePolicy.PolicyViolation;
import com.guardbench.testrun.presentation.dto.QualityGatePolicyReq;

/** 부분 입력된 Quality Gate 정책을 도메인 규칙으로 검증해 위반 필드와 이유를 반환한다. */
public final class QualityGatePolicyReqValidator
        implements ConstraintValidator<ValidQualityGatePolicy, QualityGatePolicyReq> {

    private static final String THRESHOLD_FOR_NON_GATING_MESSAGE =
            "판정에 반영하지 않는 지표에는 기준값을 넣을 수 없습니다.";
    private static final String THRESHOLD_OUT_OF_RANGE_MESSAGE =
            "기준값은 0 이상 1 이하여야 합니다.";
    private static final String NO_GATING_METRIC_MESSAGE =
            "최소 1개 지표를 판정에 반영해야 합니다.";

    @Override
    public boolean isValid(QualityGatePolicyReq policy, ConstraintValidatorContext context) {
        if (policy == null) {
            return true;
        }
        List<PolicyViolation> violations = policy.validate();
        if (violations.isEmpty()) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        for (PolicyViolation violation : violations) {
            addViolation(context, violation);
        }
        return false;
    }

    private static void addViolation(ConstraintValidatorContext context, PolicyViolation violation) {
        switch (violation) {
            case MetricViolation metricViolation -> context
                    .buildConstraintViolationWithTemplate(messageFor(metricViolation.reason()))
                    .addPropertyNode(propertyName(metricViolation.metric()))
                    .addPropertyNode("threshold")
                    .addConstraintViolation();
            case NoGatingMetricViolation ignored -> context
                    .buildConstraintViolationWithTemplate(NO_GATING_METRIC_MESSAGE)
                    .addConstraintViolation();
        }
    }

    private static String propertyName(Metric metric) {
        return switch (metric) {
            case ASSERTION_PASS_RATE -> "assertionPassRate";
            case EXECUTION_SUCCESS_RATE -> "executionSuccessRate";
            case RESPONSE_RECEIPT_RATE -> "responseReceiptRate";
        };
    }

    private static String messageFor(MetricViolationReason reason) {
        return switch (reason) {
            case THRESHOLD_FOR_NON_GATING_METRIC -> THRESHOLD_FOR_NON_GATING_MESSAGE;
            case THRESHOLD_OUT_OF_RANGE -> THRESHOLD_OUT_OF_RANGE_MESSAGE;
        };
    }
}
