package com.guardbench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.guardbench.testrun.domain.TestExecutionErrorCode;
import com.guardbench.testrun.support.fixture.TestRunPersistenceFixture;
import com.guardbench.testsupport.PostgresTestConfiguration;

/**
 * @see <a href="../../../../docs/decisions/0008-async-testrun-persistence-contract.md">ADR 0008</a>
 */
@SpringBootTest
@Import(PostgresTestConfiguration.class)
class AsyncTestRunPersistenceSchemaIntegrationTest {

    private static final Instant CREATED_AT = Instant.parse("2026-08-25T00:00:00Z");
    private static final Instant EXPIRES_AT = Instant.parse("2026-08-25T03:00:00Z");

    private TestRunPersistenceFixture fixture;

    @BeforeEach
    void resetDatabase(@Autowired JdbcTemplate jdbcTemplate) {
        fixture = new TestRunPersistenceFixture(jdbcTemplate);
        fixture.clearPersistenceTables();
    }

    @Test
    @DisplayName("비동기 TestRun의 멱등성·Outbox·두 Claim 테이블을 생성한다")
    void createsAsyncTechnicalTables(@Autowired JdbcTemplate jdbcTemplate) {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT count(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name IN (
                      'test_run_idempotency', 'outbox_event',
                      'test_run_resolution_claim', 'test_execution_claim'
                  )
                """,
                Integer.class
        );

        assertEquals(4, tableCount);
    }

    @Test
    @DisplayName("유효하지 않은 Idempotency 만료 시각과 resolution claim lease·시도 횟수는 저장하지 않는다")
    void rejectsInvalidIdempotencyAndResolutionClaimShapes(@Autowired JdbcTemplate jdbcTemplate) {
        insertTestRunFixture();

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        INSERT INTO test_run_idempotency(
                            idempotency_key, request_fingerprint, test_run_id, created_at, expires_at
                        ) VALUES (?, ?, ?, ?, ?)
                        """,
                        "run-1",
                        "a".repeat(64),
                        100L,
                        Timestamp.from(CREATED_AT),
                        Timestamp.from(CREATED_AT)
                )
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        INSERT INTO test_run_resolution_claim(
                            test_run_id, claim_token, lease_until, attempt_count, claimed_at, updated_at
                        ) VALUES (?, ?, ?, ?, ?, ?)
                        """,
                        100L,
                        UUID.fromString("00000000-0000-0000-0000-000000000001"),
                        Timestamp.from(CREATED_AT),
                        -1,
                        Timestamp.from(CREATED_AT),
                        Timestamp.from(CREATED_AT)
                )
        );
    }

    @Test
    @DisplayName("허용하지 않은 execution 결과·claim과 Outbox event 값은 저장하지 않는다")
    void rejectsInvalidExecutionResultClaimAndOutboxValues(@Autowired JdbcTemplate jdbcTemplate) {
        insertTestRunFixture();
        fixture.insertSnapshot(1000L, 100L, 11L, CREATED_AT);

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        INSERT INTO test_execution(
                            snapshot_id, result_status, error_code, error_message, started_at, completed_at
                        ) VALUES (?, 'FAILED', ?, ?, ?, ?)
                        """,
                        1000L,
                        "PROVIDER_UNAVAILABLE",
                        "안전한 오류",
                        Timestamp.from(CREATED_AT),
                        Timestamp.from(CREATED_AT)
                )
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        INSERT INTO test_execution_claim(
                            snapshot_id, claim_token, lease_until, attempt_count, claimed_at, updated_at
                        ) VALUES (?, ?, ?, ?, ?, ?)
                        """,
                        1000L,
                        UUID.fromString("00000000-0000-0000-0000-000000000002"),
                        Timestamp.from(EXPIRES_AT),
                        -1,
                        Timestamp.from(CREATED_AT),
                        Timestamp.from(CREATED_AT)
                )
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        INSERT INTO outbox_event(
                            event_id, event_type, schema_version, payload, deduplication_key,
                            status, created_at, published_at
                        ) VALUES (?, ?, ?, ?::jsonb, ?, ?, ?, ?)
                        """,
                        UUID.fromString("00000000-0000-0000-0000-000000000003"),
                        "UnknownEvent",
                        2,
                        "{}",
                        "dedup-1",
                        "PENDING",
                        Timestamp.from(CREATED_AT),
                        Timestamp.from(CREATED_AT)
                )
        );
    }

    @Test
    @DisplayName("TestExecution은 누락·미지원 오류 코드와 잘못된 timeout 코드를 저장하지 않는다")
    void rejectsInvalidTestExecutionErrorValues(@Autowired JdbcTemplate jdbcTemplate) {
        insertTestRunFixture();
        fixture.insertSnapshot(1000L, 100L, 11L, CREATED_AT);

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        INSERT INTO test_execution(
                            snapshot_id, result_status, error_stage, error_code, error_message,
                            started_at, completed_at
                        ) VALUES (?, 'FAILED', 'APPLICATION_TARGET', NULL, ?, ?, ?)
                        """,
                        1000L,
                        "안전한 오류",
                        Timestamp.from(CREATED_AT),
                        Timestamp.from(CREATED_AT)
                )
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        INSERT INTO test_execution(
                            snapshot_id, result_status, error_stage, error_code, error_message,
                            started_at, completed_at
                        ) VALUES (?, 'FAILED', 'APPLICATION_TARGET', 'UNKNOWN_ERROR', ?, ?, ?)
                        """,
                        1000L,
                        "안전한 오류",
                        Timestamp.from(CREATED_AT),
                        Timestamp.from(CREATED_AT)
                )
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        INSERT INTO test_execution(
                            snapshot_id, result_status, error_stage, error_code, error_message,
                            started_at, completed_at
                        ) VALUES (?, 'TIMED_OUT', 'APPLICATION_TARGET', 'PROVIDER_UNAVAILABLE', ?, ?, ?)
                        """,
                        1000L,
                        "안전한 오류",
                        Timestamp.from(CREATED_AT),
                        Timestamp.from(CREATED_AT)
                )
        );
    }

    @Test
    @DisplayName("모든 Domain execution error code는 DB에 저장할 수 있다")
    void acceptsEveryDomainTestExecutionErrorCode(@Autowired JdbcTemplate jdbcTemplate) {
        insertTestRunFixture();

        int index = 0;
        for (TestExecutionErrorCode errorCode : TestExecutionErrorCode.values()) {
            long snapshotId = 1100L + index;
            long sourceTestCaseId = 11L + index++;
            fixture.insertSnapshot(snapshotId, 100L, sourceTestCaseId, CREATED_AT);
            jdbcTemplate.update(
                    """
                    INSERT INTO test_execution(
                        snapshot_id, result_status, error_stage, error_code, error_message,
                        attempt_count, started_at, completed_at
                    ) VALUES (?, 'FAILED', 'APPLICATION_TARGET', ?, ?, 1, ?, ?)
                    """,
                    snapshotId,
                    errorCode.name(),
                    "안전한 오류",
                    Timestamp.from(CREATED_AT),
                    Timestamp.from(CREATED_AT));
        }

        assertEquals(TestExecutionErrorCode.values().length,
                jdbcTemplate.queryForObject("SELECT count(*) FROM test_execution", Integer.class));
    }

    @Test
    @DisplayName("유효하지 않은 Target 관측 값과 시도 횟수 조합은 DB CHECK 제약으로 거부한다")
    void rejectsInvalidTargetObservationValues(@Autowired JdbcTemplate jdbcTemplate) {
        insertTestRunFixture();
        fixture.insertSnapshot(2000L, 100L, 11L, CREATED_AT);

        // NOT_STARTED는 attempt_count가 null이어야 한다
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO test_execution(snapshot_id, result_status, attempt_count)
                VALUES (2000, 'NOT_STARTED', 1)
                """));

        // 실행된 결과는 attempt_count가 필수이며 1 이상이어야 한다
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO test_execution(
                    snapshot_id, result_status, application_response, evaluator_verdict,
                    started_at, completed_at)
                VALUES (2000, 'SUCCEEDED', 'resp', 'ALLOW', ?, ?)
                """, Timestamp.from(CREATED_AT), Timestamp.from(CREATED_AT)));

        // http_status와 time_to_headers_ms는 쌍이어야 한다
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO test_execution(
                    snapshot_id, result_status, application_response, evaluator_verdict,
                    http_status, attempt_count, started_at, completed_at)
                VALUES (2000, 'SUCCEEDED', 'resp', 'ALLOW', 200, 1, ?, ?)
                """, Timestamp.from(CREATED_AT), Timestamp.from(CREATED_AT)));

        // total_response_ms는 time_to_headers_ms보다 작을 수 없다
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO test_execution(
                    snapshot_id, result_status, application_response, evaluator_verdict,
                    http_status, time_to_headers_ms, total_response_ms, response_bytes,
                    attempt_count, started_at, completed_at)
                VALUES (2000, 'SUCCEEDED', 'resp', 'ALLOW', 200, 30, 10, 64, 1, ?, ?)
                """, Timestamp.from(CREATED_AT), Timestamp.from(CREATED_AT)));
    }

    private void insertTestRunFixture() {
        fixture.insertTestSuite(10L, CREATED_AT);
        fixture.insertTestCase(11L, 10L, CREATED_AT);
        fixture.insertQueuedTestRun(100L, 10L, 1, CREATED_AT);
    }
}
