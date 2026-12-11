-- ADR 0018: 지표별 판정 반영 여부와 응답 수신률을 저장한다.
-- 보존할 기존 데이터가 없으므로 backfill하지 않는다. 행이 있으면 NOT NULL 컬럼 추가가 실패한다.

ALTER TABLE test_run
    DROP CONSTRAINT ck_test_run_quality_gate_thresholds;

ALTER TABLE test_run
    ALTER COLUMN assertion_pass_rate_threshold DROP NOT NULL,
    ALTER COLUMN assertion_pass_rate_threshold DROP DEFAULT,
    ALTER COLUMN execution_success_rate_threshold DROP NOT NULL,
    ALTER COLUMN execution_success_rate_threshold DROP DEFAULT,
    ADD COLUMN assertion_gating BOOLEAN NOT NULL,
    ADD COLUMN execution_gating BOOLEAN NOT NULL,
    ADD COLUMN response_receipt_gating BOOLEAN NOT NULL,
    ADD COLUMN response_receipt_rate_threshold DOUBLE PRECISION;

ALTER TABLE test_run
    ADD CONSTRAINT ck_test_run_quality_gate_policy
        CHECK (
            (assertion_gating OR execution_gating OR response_receipt_gating)
            AND assertion_gating = (assertion_pass_rate_threshold IS NOT NULL)
            AND execution_gating = (execution_success_rate_threshold IS NOT NULL)
            AND response_receipt_gating = (response_receipt_rate_threshold IS NOT NULL)
            AND (assertion_pass_rate_threshold IS NULL OR assertion_pass_rate_threshold BETWEEN 0.0 AND 1.0)
            AND (execution_success_rate_threshold IS NULL OR execution_success_rate_threshold BETWEEN 0.0 AND 1.0)
            AND (response_receipt_rate_threshold IS NULL OR response_receipt_rate_threshold BETWEEN 0.0 AND 1.0)
        );

ALTER TABLE quality_gate_result
    DROP CONSTRAINT ck_quality_gate_result_shape,
    DROP CONSTRAINT ck_quality_gate_metric_ranges;

ALTER TABLE quality_gate_result
    ADD COLUMN assertion_gating BOOLEAN NOT NULL,
    ADD COLUMN execution_gating BOOLEAN NOT NULL,
    ADD COLUMN response_receipt_rate DOUBLE PRECISION,
    ADD COLUMN response_receipt_gating BOOLEAN NOT NULL,
    ADD COLUMN response_receipt_rate_threshold DOUBLE PRECISION,
    ADD COLUMN response_receipt_passed BOOLEAN;

ALTER TABLE quality_gate_result
    ADD CONSTRAINT ck_quality_gate_metric_ranges
        CHECK (
            (assertion_pass_rate IS NULL OR assertion_pass_rate BETWEEN 0.0 AND 1.0)
            AND (assertion_pass_rate_threshold IS NULL OR assertion_pass_rate_threshold BETWEEN 0.0 AND 1.0)
            AND (execution_success_rate IS NULL OR execution_success_rate BETWEEN 0.0 AND 1.0)
            AND (execution_success_rate_threshold IS NULL OR execution_success_rate_threshold BETWEEN 0.0 AND 1.0)
            AND (response_receipt_rate IS NULL OR response_receipt_rate BETWEEN 0.0 AND 1.0)
            AND (response_receipt_rate_threshold IS NULL OR response_receipt_rate_threshold BETWEEN 0.0 AND 1.0)
        ),
    ADD CONSTRAINT ck_quality_gate_has_gating_metric
        CHECK (assertion_gating OR execution_gating OR response_receipt_gating),
    -- 반영하지 않으면 기준값과 passed가 없고, 반영하며 값이 있으면 passed = (value >= threshold)다.
    ADD CONSTRAINT ck_quality_gate_assertion_decision
        CHECK (
            assertion_gating = (assertion_pass_rate_threshold IS NOT NULL)
            AND (assertion_passed IS NOT NULL) = (assertion_gating AND assertion_pass_rate IS NOT NULL)
            AND (assertion_passed IS NULL
                 OR assertion_passed = (assertion_pass_rate >= assertion_pass_rate_threshold))
        ),
    ADD CONSTRAINT ck_quality_gate_execution_decision
        CHECK (
            execution_gating = (execution_success_rate_threshold IS NOT NULL)
            AND (execution_passed IS NOT NULL) = (execution_gating AND execution_success_rate IS NOT NULL)
            AND (execution_passed IS NULL
                 OR execution_passed = (execution_success_rate >= execution_success_rate_threshold))
        ),
    ADD CONSTRAINT ck_quality_gate_response_receipt_decision
        CHECK (
            response_receipt_gating = (response_receipt_rate_threshold IS NOT NULL)
            AND (response_receipt_passed IS NOT NULL)
                = (response_receipt_gating AND response_receipt_rate IS NOT NULL)
            AND (response_receipt_passed IS NULL
                 OR response_receipt_passed = (response_receipt_rate >= response_receipt_rate_threshold))
        ),
    -- 기준 미달인 반영 지표가 있으면 FAIL, 그렇지 않고 값이 없는 반영 지표가 있으면 NOT_EVALUATED다.
    ADD CONSTRAINT ck_quality_gate_status_decision
        CHECK (
            gate_status = CASE
                WHEN assertion_passed IS FALSE
                    OR execution_passed IS FALSE
                    OR response_receipt_passed IS FALSE
                    THEN 'FAIL'
                WHEN (assertion_gating AND assertion_pass_rate IS NULL)
                    OR (execution_gating AND execution_success_rate IS NULL)
                    OR (response_receipt_gating AND response_receipt_rate IS NULL)
                    THEN 'NOT_EVALUATED'
                ELSE 'PASS'
            END
        );
