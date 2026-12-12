package com.guardbench.testrun.presentation.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import com.guardbench.testrun.presentation.dto.QualityGatePolicyReq;

/** 부분 입력된 Quality Gate 정책을 도메인 해석 규칙으로 검증한다. */
public final class QualityGatePolicyReqValidator
        implements ConstraintValidator<ValidQualityGatePolicy, QualityGatePolicyReq> {

    @Override
    public boolean isValid(QualityGatePolicyReq policy, ConstraintValidatorContext context) {
        if (policy == null) {
            return true;
        }
        try {
            policy.toDomain();
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
