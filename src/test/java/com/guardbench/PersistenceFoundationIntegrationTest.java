package com.guardbench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.guardbench.testsupport.PostgresTestConfiguration;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class PersistenceFoundationIntegrationTest {

    @Test
    @DisplayName("빈 PostgreSQL에 V1부터 V6까지 Flyway 스키마를 순서대로 적용한다")
    void appliesApprovedSchemaToPostgreSql(@Autowired Flyway flyway, @Autowired JdbcTemplate jdbcTemplate) {
        MigrationInfo current = flyway.info().current();
        assertNotNull(current);
        assertEquals("6", current.getVersion().getVersion());
        Integer tableCount = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name IN (
                    'test_suite', 'test_case', 'test_run', 'test_case_snapshot', 'test_execution',
                    'assertion_result', 'change_result', 'quality_gate_result', 'test_run_idempotency',
                    'outbox_event', 'test_run_resolution_claim', 'test_execution_claim',
                    'target_reference', 'http_endpoint_target', 'evaluator_reference',
                    'test_case_bulk_idempotency')
                """, Integer.class);
        assertEquals(16, tableCount);
        assertEquals(0, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name IN ('bedrock_guardrail_target', 'bedrock_guardrail_evaluator')
                """, Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'test_case'
                  AND column_name = 'deleted_at'
                """, Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.table_constraints
                WHERE table_schema = 'public'
                  AND constraint_name IN ('fk_snapshot_source_test_case', 'fk_test_run_suite')
                """, Integer.class));
        assertSelectableQualityGateSchema(jdbcTemplate, "public");
        assertTargetObservationSchema(jdbcTemplate, "public");
        assertEquals(1, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.table_constraints
                WHERE table_schema = 'public'
                  AND constraint_name = 'ck_test_case_bulk_idempotency_completion'
                """, Integer.class));
        assertEquals(2, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.table_constraints
                WHERE table_schema = 'public'
                  AND constraint_name IN ('ck_execution_error_code', 'ck_execution_timeout_error_code')
                """, Integer.class));
    }

    @Test
    @DisplayName("기존 V3 PostgreSQL에는 checksum 오류 없이 이후 migration만 적용한다")
    void upgradesExistingV3SchemaWithoutChecksumMismatch(
            @Autowired Flyway applicationFlyway,
            @Autowired JdbcTemplate jdbcTemplate) {
        String schema = "flyway_upgrade_test";
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        jdbcTemplate.execute("CREATE SCHEMA " + schema);

        try {
            Flyway v3Flyway = Flyway.configure()
                    .dataSource(applicationFlyway.getConfiguration().getDataSource())
                    .defaultSchema(schema)
                    .schemas(schema)
                    .locations("classpath:db/migration")
                    .target("3")
                    .load();
            v3Flyway.migrate();

            MigrationInfo appliedV3 = v3Flyway.info().current();
            assertEquals("3", appliedV3.getVersion().getVersion());
            assertNotNull(appliedV3.getChecksum());
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM information_schema.tables
                    WHERE table_schema = ? AND table_name = 'test_case_bulk_idempotency'
                    """, Integer.class, schema));

            Flyway upgradeFlyway = Flyway.configure()
                    .dataSource(applicationFlyway.getConfiguration().getDataSource())
                    .defaultSchema(schema)
                    .schemas(schema)
                    .locations("classpath:db/migration")
                    .load();
            upgradeFlyway.migrate();

            assertEquals("6", upgradeFlyway.info().current().getVersion().getVersion());
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM information_schema.tables
                    WHERE table_schema = ? AND table_name = 'test_case_bulk_idempotency'
                    """, Integer.class, schema));
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM information_schema.table_constraints
                    WHERE table_schema = ? AND constraint_name = 'ck_test_case_bulk_idempotency_completion'
                    """, Integer.class, schema));
            assertEquals(2, jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM information_schema.table_constraints
                    WHERE table_schema = ?
                      AND constraint_name IN ('ck_execution_error_code', 'ck_execution_timeout_error_code')
                    """, Integer.class, schema));
        } finally {
            jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    @Test
    @DisplayName("V4 PostgreSQL에는 V5를 적용해 Quality Gate 컬럼을 선택 가능한 지표 구조로 바꾼다")
    void upgradesExistingV4SchemaToSelectableQualityGate(
            @Autowired Flyway applicationFlyway,
            @Autowired JdbcTemplate jdbcTemplate) {
        String schema = "flyway_v5_upgrade_test";
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        jdbcTemplate.execute("CREATE SCHEMA " + schema);

        try {
            Flyway v4Flyway = Flyway.configure()
                    .dataSource(applicationFlyway.getConfiguration().getDataSource())
                    .defaultSchema(schema)
                    .schemas(schema)
                    .locations("classpath:db/migration")
                    .target("4")
                    .load();
            v4Flyway.migrate();
            assertEquals("4", v4Flyway.info().current().getVersion().getVersion());

            Flyway upgradeFlyway = Flyway.configure()
                    .dataSource(applicationFlyway.getConfiguration().getDataSource())
                    .defaultSchema(schema)
                    .schemas(schema)
                    .locations("classpath:db/migration")
                    .target("5")
                    .load();

            assertEquals(1, upgradeFlyway.migrate().migrationsExecuted);
            assertEquals("5", upgradeFlyway.info().current().getVersion().getVersion());
            upgradeFlyway.validate();
            assertSelectableQualityGateSchema(jdbcTemplate, schema);
        } finally {
            jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    @Test
    @DisplayName("V5 PostgreSQL에는 V6만 적용해 test_execution에 Target 관측 컬럼과 제약을 추가한다")
    void upgradesExistingV5SchemaToTargetObservations(
            @Autowired Flyway applicationFlyway,
            @Autowired JdbcTemplate jdbcTemplate) {
        String schema = "flyway_v6_upgrade_test";
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        jdbcTemplate.execute("CREATE SCHEMA " + schema);

        try {
            Flyway v5Flyway = Flyway.configure()
                    .dataSource(applicationFlyway.getConfiguration().getDataSource())
                    .defaultSchema(schema)
                    .schemas(schema)
                    .locations("classpath:db/migration")
                    .target("5")
                    .load();
            v5Flyway.migrate();
            assertEquals("5", v5Flyway.info().current().getVersion().getVersion());

            Flyway upgradeFlyway = Flyway.configure()
                    .dataSource(applicationFlyway.getConfiguration().getDataSource())
                    .defaultSchema(schema)
                    .schemas(schema)
                    .locations("classpath:db/migration")
                    .load();

            assertEquals(1, upgradeFlyway.migrate().migrationsExecuted);
            assertEquals("6", upgradeFlyway.info().current().getVersion().getVersion());
            upgradeFlyway.validate();
            assertTargetObservationSchema(jdbcTemplate, schema);
        } finally {
            jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    private static void assertTargetObservationSchema(JdbcTemplate jdbcTemplate, String schema) {
        assertEquals(5, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'test_execution'
                  AND column_name IN (
                    'http_status', 'time_to_headers_ms', 'total_response_ms',
                    'response_bytes', 'attempt_count')
                """, Integer.class, schema));
        assertEquals(5, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.table_constraints
                WHERE table_schema = ? AND table_name = 'test_execution'
                  AND constraint_name IN (
                    'ck_execution_http_status_range',
                    'ck_execution_headers_observation_pair',
                    'ck_execution_observation_non_negative',
                    'ck_execution_body_observation_consistency',
                    'ck_execution_attempt_count')
                """, Integer.class, schema));
    }

    private static void assertSelectableQualityGateSchema(JdbcTemplate jdbcTemplate, String schema) {
        assertEquals(6, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'test_run'
                  AND column_name IN (
                    'assertion_gating', 'assertion_pass_rate_threshold',
                    'execution_gating', 'execution_success_rate_threshold',
                    'response_receipt_gating', 'response_receipt_rate_threshold')
                  AND column_default IS NULL
                """, Integer.class, schema));
        assertEquals(12, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'quality_gate_result'
                  AND column_name IN (
                    'assertion_pass_rate', 'assertion_gating',
                    'assertion_pass_rate_threshold', 'assertion_passed',
                    'execution_success_rate', 'execution_gating',
                    'execution_success_rate_threshold', 'execution_passed',
                    'response_receipt_rate', 'response_receipt_gating',
                    'response_receipt_rate_threshold', 'response_receipt_passed')
                """, Integer.class, schema));
        assertEquals(0, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.table_constraints
                WHERE table_schema = ?
                  AND constraint_name IN ('ck_test_run_quality_gate_thresholds', 'ck_quality_gate_result_shape')
                """, Integer.class, schema));
        assertEquals(7, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.table_constraints
                WHERE table_schema = ?
                  AND constraint_name IN (
                    'ck_test_run_quality_gate_policy', 'ck_quality_gate_metric_ranges',
                    'ck_quality_gate_has_gating_metric', 'ck_quality_gate_assertion_decision',
                    'ck_quality_gate_execution_decision', 'ck_quality_gate_response_receipt_decision',
                    'ck_quality_gate_status_decision')
                """, Integer.class, schema));
    }

    @Test
    @DisplayName("HTTP Endpoint는 host 없는 URL을 DB 단독 저장으로 허용하지 않는다")
    void rejectsHttpEndpointWithoutHost(@Autowired JdbcTemplate jdbcTemplate) {
        String referenceId = "invalid-http-endpoint-url";
        jdbcTemplate.update("INSERT INTO target_reference(reference_id, target_type) VALUES (?, 'HTTP_ENDPOINT')", referenceId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO http_endpoint_target(reference_id, endpoint_url, model) VALUES (?, 'http://', 'test-model')", referenceId));
    }

    @Test
    @DisplayName("HTTP Endpoint는 model 없는 저장을 허용하지 않는다")
    void rejectsHttpEndpointWithoutModel(@Autowired JdbcTemplate jdbcTemplate) {
        String referenceId = "missing-http-endpoint-model";
        jdbcTemplate.update("INSERT INTO target_reference(reference_id, target_type) VALUES (?, 'HTTP_ENDPOINT')", referenceId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO http_endpoint_target(reference_id, endpoint_url) VALUES (?, 'https://example.com/v1/chat/completions')",
                referenceId));
    }
}
