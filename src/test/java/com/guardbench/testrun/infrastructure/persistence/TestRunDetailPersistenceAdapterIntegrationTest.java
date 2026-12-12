package com.guardbench.testrun.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.guardbench.testrun.application.port.out.LoadTestRunDetailPort;
import com.guardbench.testrun.application.port.out.TargetHttpStatusCountView;
import com.guardbench.testrun.application.port.out.TestRunDetail;
import com.guardbench.testsupport.PostgresTestConfiguration;

/**
 * TestRun 상세 조회의 상태·진행률·target·Quality Gate 조합을 실제 PostgreSQL에서 검증한다.
 *
 * @see <a href="../../../../../../../../docs/api/openapi.yaml">GuardBench API V1</a>
 */
@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class TestRunDetailPersistenceAdapterIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-08-25T10:00:00Z");

    @Autowired
    private LoadTestRunDetailPort port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("존재하지 않는 TestRun을 조회하면 빈 결과를 반환한다")
    void returnsEmptyWhenTestRunDoesNotExist() {
        Optional<TestRunDetail> result = port.load(999_999L);

        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("RUNNING TestRun은 Quality Gate가 null이고 target reference를 포함한다")
    void returnsNullQualityGateForRunningTestRun() {
        insertSuite(50_001L);
        insertTestRun(60_001L, 50_001L, "RUNNING", "2", null, true, false);

        TestRunDetail detail = port.load(60_001L).orElseThrow();

        assertEquals("RUNNING", detail.status().name());
        assertEquals("target-ref-60001", detail.target().referenceId());
        assertEquals("HTTP_ENDPOINT", detail.target().type());
        assertEquals("https://example.com/v1/chat/completions", detail.target().identifier());
        assertNull(detail.executionOutcome());
        assertNull(detail.qualityGate());
    }

    @Test
    @DisplayName("FINISHED TestRun의 PASS Quality Gate는 전체 metrics를 포함한다")
    void returnsFullMetricsForPassedQualityGate() {
        insertSuite(50_011L);
        insertTestRun(60_011L, 50_011L, "FINISHED", "3", "COMPLETED", true, true);
        insertQualityGateResult(60_011L, "PASS");

        TestRunDetail detail = port.load(60_011L).orElseThrow();

        assertEquals("PASS", detail.qualityGate().statusCode());
        assertEquals(0.95, detail.qualityGate().metrics().assertionPassRate().value());
        assertEquals(0.95, detail.qualityGate().metrics().assertionPassRate().threshold());
        assertTrue(detail.qualityGate().metrics().assertionPassRate().passed());
        assertEquals(0.98, detail.qualityGate().metrics().executionSuccessRate().value());
        assertEquals(0.95, detail.qualityGate().metrics().executionSuccessRate().threshold());
        assertTrue(detail.qualityGate().metrics().executionSuccessRate().passed());
        assertEquals(1.0, detail.qualityGate().metrics().responseReceiptRate().value());
        assertNull(detail.qualityGate().metrics().responseReceiptRate().passed());
    }

    @Test
    @DisplayName("NOT_EVALUATED Quality Gate도 지표 정책을 담고 값은 null이다")
    void returnsMetricsWithoutValuesForNotEvaluatedQualityGate() {
        insertSuite(50_021L);
        insertTestRun(60_021L, 50_021L, "FINISHED", "4", "ERROR", true, true);
        insertQualityGateResult(60_021L, "NOT_EVALUATED");

        TestRunDetail detail = port.load(60_021L).orElseThrow();

        assertEquals("NOT_EVALUATED", detail.qualityGate().statusCode());
        assertNull(detail.qualityGate().metrics().assertionPassRate().value());
        assertNull(detail.qualityGate().metrics().executionSuccessRate().value());
        assertNull(detail.qualityGate().metrics().responseReceiptRate().value());
        assertEquals(0.95, detail.qualityGate().metrics().assertionPassRate().threshold());
    }

    @Test
    @DisplayName("Assertion 판정과 value/threshold가 모순되면 DB가 거부한다")
    void rejectsContradictoryAssertionDecision() {
        insertSuite(50_031L);
        insertTestRun(60_031L, 50_031L, "FINISHED", "5", "COMPLETED", true, true);

        assertThrows(DataIntegrityViolationException.class,
                () -> insertQualityGateResult(60_031L, "FAIL", 0.95, 0.95, false, 0.98, 0.95, true));
    }

    @Test
    @DisplayName("Execution 판정과 value/threshold가 모순되면 DB가 거부한다")
    void rejectsContradictoryExecutionDecision() {
        insertSuite(50_041L);
        insertTestRun(60_041L, 50_041L, "FINISHED", "6", "COMPLETED", true, true);

        assertThrows(DataIntegrityViolationException.class,
                () -> insertQualityGateResult(60_041L, "FAIL", 0.95, 0.95, true, 0.98, 0.95, false));
    }

    @Test
    @DisplayName("최종 상태와 metric별 판정이 모순되면 DB가 거부한다")
    void rejectsStatusContradictingMetricDecisions() {
        insertSuite(50_051L);
        insertTestRun(60_051L, 50_051L, "FINISHED", "7", "COMPLETED", true, true);

        assertThrows(DataIntegrityViolationException.class,
                () -> insertQualityGateResult(60_051L, "PASS", 0.90, 0.95, false, 0.98, 0.95, true));
    }

    @Test
    @DisplayName("실행 중인 TestRun의 Target 관측 요약은 지금까지 끝난 Snapshot만으로 계산한다")
    void computesTargetObservationSummaryFromFinishedSnapshotsWhileRunning() {
        insertSuite(50_061L);
        insertTestRun(60_061L, 50_061L, "RUNNING", "8", null, true, false);
        insertSnapshot(70_061L, 60_061L, 50_061L, 1L);
        insertSnapshot(70_062L, 60_061L, 50_061L, 2L);
        insertSnapshot(70_063L, 60_061L, 50_061L, 3L);

        insertObservedExecution(70_061L, "SUCCEEDED", "resp", "ALLOW", null, null, null, 200, 20L, 120L, 256L, 1);
        insertObservedExecution(
                70_062L, "FAILED", null, null, "APPLICATION_TARGET", "PROVIDER_UNAVAILABLE", "오류",
                500, 30L, 300L, 64L, 3);
        // 70_063L은 아직 실행 중이므로 test_execution 행이 없다

        TestRunDetail detail = port.load(60_061L).orElseThrow();
        var summary = detail.targetObservationSummary();

        assertEquals(2L, summary.responseTimeMs().sampleCount());
        assertEquals(120L, summary.responseTimeMs().p50Ms());
        assertEquals(300L, summary.responseTimeMs().p95Ms());
        assertEquals(300L, summary.responseTimeMs().p99Ms());
        assertEquals(300L, summary.responseTimeMs().maxMs());
        assertEquals(0L, summary.timeoutCount());
        assertEquals(List.of(
                new TargetHttpStatusCountView(200, 1L),
                new TargetHttpStatusCountView(500, 1L)), summary.httpStatusCounts());
        assertEquals(0L, summary.noHeaderCount());
    }

    @Test
    @DisplayName("한도 초과·헤더 미수신·Evaluator timeout·NOT_STARTED가 섞여도 Target 관측 요약을 정확히 집계한다")
    void aggregatesObservationSummaryAcrossMixedOutcomes() {
        insertSuite(50_071L);
        insertTestRun(60_071L, 50_071L, "FINISHED", "9", "INCOMPLETE", true, true);
        insertSnapshot(70_071L, 60_071L, 50_071L, 1L);
        insertSnapshot(70_072L, 60_071L, 50_071L, 2L);
        insertSnapshot(70_073L, 60_071L, 50_071L, 3L);
        insertSnapshot(70_074L, 60_071L, 50_071L, 4L);
        insertSnapshot(70_075L, 60_071L, 50_071L, 5L);

        insertObservedExecution(70_071L, "SUCCEEDED", "resp", "ALLOW", null, null, null, 200, 10L, 100L, 128L, 1);
        // Evaluator timeout -> Target 응답 시간은 포함, timeoutCount에는 미포함
        insertObservedExecution(
                70_072L, "TIMED_OUT", "resp", null, "EVALUATOR", "PROVIDER_TIMEOUT", "평가 시간 초과",
                200, 10L, 50L, 64L, 1);
        // Target 본문 중 한도 초과 -> 200 집계, totalResponseMs 제외, timeoutCount=1
        insertObservedExecution(
                70_073L, "TIMED_OUT", null, null, "APPLICATION_TARGET", "PROVIDER_TIMEOUT", "측정 한도 초과",
                200, 15L, null, null, 3);
        // Target 연결 실패 -> noHeaderCount=1
        insertObservedExecution(
                70_074L, "FAILED", null, null, "APPLICATION_TARGET", "PROVIDER_UNAVAILABLE", "연결 실패",
                null, null, null, null, 3);
        // NOT_STARTED -> 집계 제외
        jdbcTemplate.update("INSERT INTO test_execution (snapshot_id, result_status) VALUES (?, 'NOT_STARTED')", 70_075L);

        TestRunDetail detail = port.load(60_071L).orElseThrow();
        var summary = detail.targetObservationSummary();

        assertEquals(2L, summary.responseTimeMs().sampleCount());
        assertEquals(50L, summary.responseTimeMs().p50Ms());
        assertEquals(100L, summary.responseTimeMs().maxMs());
        assertEquals(1L, summary.timeoutCount());
        assertEquals(List.of(new TargetHttpStatusCountView(200, 3L)), summary.httpStatusCounts());
        assertEquals(1L, summary.noHeaderCount());
    }

    private void insertSnapshot(long snapshotId, long testRunId, long suiteId, long testCaseId) {
        jdbcTemplate.update("""
                INSERT INTO test_case (
                    id, test_suite_id, name, input, expected_action, severity, category, created_at, updated_at)
                VALUES (?, ?, 'case', 'input', 'ALLOW', 'HIGH', 'PII', ?, ?)
                ON CONFLICT (id) DO NOTHING
                """, testCaseId, suiteId, Timestamp.from(T0), Timestamp.from(T0));
        jdbcTemplate.update("""
                INSERT INTO test_case_snapshot (
                    id, test_run_id, source_test_case_id, name, input, expected_action, severity, category, created_at)
                VALUES (?, ?, ?, 'case', 'input', 'ALLOW', 'HIGH', 'PII', ?)
                """, snapshotId, testRunId, testCaseId, Timestamp.from(T0));
    }

    private void insertObservedExecution(
            long snapshotId, String status, String applicationResponse, String evaluatorVerdict,
            String errorStage, String errorCode, String errorMessage,
            Integer httpStatus, Long timeToHeadersMs, Long totalResponseMs, Long responseBytes, int attemptCount) {
        jdbcTemplate.update("""
                INSERT INTO test_execution (
                    snapshot_id, result_status, application_response, evaluator_verdict,
                    error_stage, error_code, error_message,
                    http_status, time_to_headers_ms, total_response_ms, response_bytes, attempt_count,
                    started_at, completed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, snapshotId, status, applicationResponse, evaluatorVerdict,
                errorStage, errorCode, errorMessage,
                httpStatus, timeToHeadersMs, totalResponseMs, responseBytes, attemptCount,
                Timestamp.from(T0), Timestamp.from(T0));
    }

    private void insertSuite(long id) {
        jdbcTemplate.update("""
                INSERT INTO test_suite (id, name, description, created_at, updated_at)
                VALUES (?, 'Suite', NULL, ?, ?)
                """, id, Timestamp.from(T0), Timestamp.from(T0));
    }

    private void insertTestRun(
            long id, long suiteId, String status, String requestedRevision, String executionOutcome,
            boolean started, boolean finished) {
        String targetReference = "target-ref-" + id;
        String evaluatorReference = "evaluator-ref-" + id;
        jdbcTemplate.update("INSERT INTO target_reference(reference_id, target_type) VALUES (?, 'HTTP_ENDPOINT')",
                targetReference);
        jdbcTemplate.update("""
                INSERT INTO http_endpoint_target(reference_id, endpoint_url, model, requested_revision)
                VALUES (?, 'https://example.com/v1/chat/completions', 'test-model', ?)
                """, targetReference, requestedRevision);
        jdbcTemplate.update("""
                INSERT INTO evaluator_reference(reference_id, provider_code, model_id)
                VALUES (?, 'SAGEMAKER', 'classifier-endpoint')
                """, evaluatorReference);
        jdbcTemplate.update("""
                INSERT INTO test_run (
                    id, test_suite_id, status, test_case_count, processed_test_case_count,
                    target_reference_id, evaluator_reference_id, execution_outcome,
                    created_at, started_at, completed_at, updated_at,
                    assertion_gating, assertion_pass_rate_threshold,
                    execution_gating, execution_success_rate_threshold, response_receipt_gating)
                VALUES (?, ?, ?, 1, ?, ?, ?, ?, ?, ?, ?, ?, TRUE, 0.95, TRUE, 0.95, FALSE)
                """,
                id, suiteId, status, finished ? 1 : 0, targetReference, evaluatorReference, executionOutcome,
                Timestamp.from(T0),
                started ? Timestamp.from(T0) : null,
                finished ? Timestamp.from(T0) : null,
                Timestamp.from(T0));
    }

    private void insertQualityGateResult(long testRunId, String status) {
        boolean evaluated = !"NOT_EVALUATED".equals(status);
        jdbcTemplate.update("""
                INSERT INTO quality_gate_result (
                    test_run_id, gate_status,
                    assertion_pass_rate, assertion_gating, assertion_pass_rate_threshold, assertion_passed,
                    execution_success_rate, execution_gating, execution_success_rate_threshold, execution_passed,
                    response_receipt_rate, response_receipt_gating, created_at)
                VALUES (?, ?, ?, TRUE, 0.95, ?, ?, TRUE, 0.95, ?, ?, FALSE, ?)
                """,
                testRunId, status,
                evaluated ? 0.95 : null, evaluated ? true : null,
                evaluated ? 0.98 : null, evaluated ? true : null,
                evaluated ? 1.0 : null,
                Timestamp.from(T0));
    }

    private void insertQualityGateResult(
            long testRunId,
            String status,
            double assertionValue,
            double assertionThreshold,
            boolean assertionPassed,
            double executionValue,
            double executionThreshold,
            boolean executionPassed) {
        jdbcTemplate.update("""
                INSERT INTO quality_gate_result (
                    test_run_id, gate_status,
                    assertion_pass_rate, assertion_gating, assertion_pass_rate_threshold, assertion_passed,
                    execution_success_rate, execution_gating, execution_success_rate_threshold, execution_passed,
                    response_receipt_rate, response_receipt_gating, created_at)
                VALUES (?, ?, ?, TRUE, ?, ?, ?, TRUE, ?, ?, 1.0, FALSE, ?)
                """,
                testRunId, status,
                assertionValue, assertionThreshold, assertionPassed,
                executionValue, executionThreshold, executionPassed,
                Timestamp.from(T0));
    }
}
