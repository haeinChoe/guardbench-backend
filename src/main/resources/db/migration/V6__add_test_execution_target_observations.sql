-- ADR 0019: Snapshot별 Target 관측 값과 실행 시도 횟수를 test_execution에 저장한다.
-- 보존할 기존 데이터가 없으므로 backfill하지 않는다.

ALTER TABLE test_execution
    ADD COLUMN http_status INTEGER,
    ADD COLUMN time_to_headers_ms BIGINT,
    ADD COLUMN total_response_ms BIGINT,
    ADD COLUMN response_bytes BIGINT,
    ADD COLUMN attempt_count INTEGER;

ALTER TABLE test_execution
    ADD CONSTRAINT ck_execution_http_status_range
        CHECK (http_status IS NULL OR http_status BETWEEN 100 AND 599),
    ADD CONSTRAINT ck_execution_headers_observation_pair
        CHECK ((http_status IS NULL) = (time_to_headers_ms IS NULL)),
    ADD CONSTRAINT ck_execution_observation_non_negative
        CHECK (
            (time_to_headers_ms IS NULL OR time_to_headers_ms >= 0)
            AND (total_response_ms IS NULL OR total_response_ms >= 0)
            AND (response_bytes IS NULL OR response_bytes >= 0)
        ),
    ADD CONSTRAINT ck_execution_body_observation_consistency
        CHECK (
            (total_response_ms IS NULL) = (response_bytes IS NULL)
            AND (
                total_response_ms IS NULL
                OR (time_to_headers_ms IS NOT NULL AND total_response_ms >= time_to_headers_ms)
            )
        ),
    ADD CONSTRAINT ck_execution_attempt_count
        CHECK (
            (
                result_status = 'NOT_STARTED'
                AND attempt_count IS NULL
                AND http_status IS NULL
                AND time_to_headers_ms IS NULL
                AND total_response_ms IS NULL
                AND response_bytes IS NULL
            )
            OR (
                result_status <> 'NOT_STARTED'
                AND attempt_count IS NOT NULL
                AND attempt_count >= 1
            )
        );
