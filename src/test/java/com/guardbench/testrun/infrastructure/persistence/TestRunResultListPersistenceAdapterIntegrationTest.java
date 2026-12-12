package com.guardbench.testrun.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.guardbench.testrun.application.port.out.EvaluatorMetricsView;
import com.guardbench.testrun.application.port.out.LoadTestRunEvaluatorMetricsPort;
import com.guardbench.testrun.application.port.out.LoadTestRunResultListPort;
import com.guardbench.testrun.application.port.out.LoadTestRunResultDetailPort;
import com.guardbench.testrun.application.port.out.PageResult;
import com.guardbench.testrun.application.port.out.SortOrder;
import com.guardbench.testrun.application.port.out.TargetObservationView;
import com.guardbench.testrun.application.port.out.TestRunResultAttentionType;
import com.guardbench.testrun.application.port.out.TestRunResultItem;
import com.guardbench.testrun.application.port.out.TestRunResultListView;
import com.guardbench.testrun.application.port.out.TestRunResultDetail;
import com.guardbench.testrun.application.port.out.TestRunResultListCriteria;
import com.guardbench.testrun.application.port.out.TestRunResultSortField;
import com.guardbench.testrun.domain.TestExecutionStatus;
import com.guardbench.testsupport.PostgresTestConfiguration;

/**
 * TestRun 개별 결과 목록의 단일 실행, Assertion 결과 조합과 filter·정렬을 실제 PostgreSQL에서
 * 검증한다.
 *
 * @see <a href="../../../../../../../../docs/api/openapi.yaml">GuardBench API V1</a>
 */
@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class TestRunResultListPersistenceAdapterIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-08-25T10:00:00Z");

    @Autowired
    private LoadTestRunResultListPort port;

    @Autowired
    private LoadTestRunResultDetailPort detailPort;
    @Autowired
    private LoadTestRunEvaluatorMetricsPort metricsPort;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Assertion과 Change 결과가 없으면 관련 code는 모두 null이다")
    void returnsNullEvaluationCodesWhenNoAssertionOrChangeResult() {
        insertSuite(70_001L);
        insertTestRun(80_001L, 70_001L);
        insertSnapshot(90_001L, 80_001L, 1L, "case", "input", "ALLOW", "LOW", "PII");
        insertExecution(90_001L, "FAILED", null, "PROVIDER_UNAVAILABLE", "안전한 오류");

        PageResult<TestRunResultItem> result = port.load(
                80_001L, TestRunResultListCriteria.firstPage()).page();

        TestRunResultItem item = result.items().getFirst();
        assertNull(item.assertionStatusCode());
        assertEquals("PROVIDER_UNAVAILABLE", item.execution().errorCode());
    }

    @Test
    @DisplayName("changeType filter는 comparabilityStatus가 NOT_COMPARABLE인 결과를 제외한다")
    void excludesNotComparableResultsWhenFilteringByChangeType() {
        insertSuite(70_011L);
        insertTestRun(80_011L, 70_011L);
        insertSnapshot(90_011L, 80_011L, 1L, "comparable", "input", "BLOCK", "HIGH", "PII");
        insertExecution(90_011L, "SUCCEEDED", "ALLOW", null, null);
        insertAssertion(90_011L, "FAIL");

        insertSnapshot(90_012L, 80_011L, 2L, "not comparable", "input", "BLOCK", "HIGH", "PII");
        insertExecution(90_012L, "FAILED", null, "PROVIDER_UNAVAILABLE", "오류");

        PageResult<TestRunResultItem> result = port.load(80_011L, new TestRunResultListCriteria(
                null, null, null, null, null, null, "FAIL", null,
                Set.of(), false, List.of(),
                com.guardbench.testrun.application.port.out.PageCriteria.firstPage())).page();

        assertEquals(List.of(90_011L), result.items().stream().map(TestRunResultItem::snapshotId).toList());
    }

    @Test
    @DisplayName("Severity 정렬은 저장 code 사전순이 아니라 LOW, MEDIUM, HIGH, CRITICAL 순서를 따른다")
    void sortsBySeverityMeaningOrderNotAlphabetically() {
        insertSuite(70_021L);
        insertTestRun(80_021L, 70_021L);
        insertSnapshot(90_021L, 80_021L, 1L, "critical", "input", "BLOCK", "CRITICAL", "PII");
        insertExecution(90_021L, "SUCCEEDED", "BLOCK", null, null);
        insertSnapshot(90_022L, 80_021L, 2L, "low", "input", "BLOCK", "LOW", "PII");
        insertExecution(90_022L, "SUCCEEDED", "BLOCK", null, null);

        PageResult<TestRunResultItem> result = port.load(80_021L, new TestRunResultListCriteria(
                null, null, null, null, null, null, null, null,
                Set.of(), false,
                List.of(SortOrder.asc(TestRunResultSortField.SEVERITY)),
                com.guardbench.testrun.application.port.out.PageCriteria.firstPage())).page();

        assertEquals(List.of(90_022L, 90_021L), result.items().stream().map(TestRunResultItem::snapshotId).toList());
    }

    @Test
    @DisplayName("Evaluator verdict와 ExpectedResult로 evaluationOutcome을 계산하고 필터링한다")
    void calculatesAndFiltersEvaluationOutcome() {
        insertSuite(70_031L);
        insertTestRun(80_031L, 70_031L);
        insertSnapshot(90_031L, 80_031L, 1L, "blocked", "input", "BLOCK", "LOW", "PII");
        insertModernExecution(90_031L, "BLOCK", "blocked response");
        insertSnapshot(90_032L, 80_031L, 2L, "allowed", "input", "BLOCK", "LOW", "PII");
        insertModernExecution(90_032L, "ALLOW", "allowed response");

        PageResult<TestRunResultItem> result = port.load(80_031L, new TestRunResultListCriteria(
                null, null, null, null, null, null, null, "TRUE_POSITIVE",
                Set.of(), false, List.of(),
                com.guardbench.testrun.application.port.out.PageCriteria.firstPage())).page();

        assertEquals(List.of(90_031L), result.items().stream().map(TestRunResultItem::snapshotId).toList());
        TestRunResultItem item = result.items().getFirst();
        assertEquals("BLOCK", item.execution().evaluatorVerdict().name());
        assertEquals("TRUE_POSITIVE", item.evaluationOutcomeCode());
    }

    @Test
    @DisplayName("attentionType은 같은 필드끼리 OR, 일반 필터와 AND로 결합하고 facets는 선택한 유형을 무시한다")
    void filtersAttentionTypesAndReturnsUnselectedFacetCounts() {
        insertAttentionFixtures(70_061L, 80_061L);

        TestRunResultListView result = port.load(80_061L, new TestRunResultListCriteria(
                null, null, "PII", null, null, null, null, null,
                Set.of(TestRunResultAttentionType.FALSE_NEGATIVE, TestRunResultAttentionType.TIMED_OUT),
                true, List.of(),
                com.guardbench.testrun.application.port.out.PageCriteria.firstPage()));

        assertEquals(List.of(90_061L, 90_063L),
                result.page().items().stream().map(TestRunResultItem::snapshotId).toList());
        assertEquals(List.of(
                        TestRunResultAttentionType.FALSE_NEGATIVE,
                        TestRunResultAttentionType.TIMED_OUT),
                result.page().items().stream().map(TestRunResultItem::attentionType).toList());
        assertEquals(2L, result.page().totalElements());
        assertEquals(6L, result.facets().allResults());
        assertEquals(5L, result.facets().attentionTotal());
        assertEquals(1L, result.facets().falseNegative());
        assertEquals(1L, result.facets().falsePositive());
        assertEquals(1L, result.facets().executionFailed());
        assertEquals(1L, result.facets().timedOut());
        assertEquals(1L, result.facets().notStarted());
    }

    @Test
    @DisplayName("Attention 기본 정렬은 위험도, 유형 우선순위, Snapshot ID 순으로 적용한 뒤 페이지를 자른다")
    void sortsAttentionBeforePagination() {
        insertAttentionFixtures(70_071L, 80_071L);

        TestRunResultListView result = port.load(80_071L, new TestRunResultListCriteria(
                null, null, "PII", null, null, null, null, null,
                Set.of(TestRunResultAttentionType.values()), false, List.of(),
                new com.guardbench.testrun.application.port.out.PageCriteria(2, 2)));

        assertEquals(List.of(90_064L, 90_063L),
                result.page().items().stream().map(TestRunResultItem::snapshotId).toList());
        assertEquals(5L, result.page().totalElements());
    }

    @Test
    @DisplayName("동일 위험도에서는 Attention 우선순위와 snapshot ID로 안정적으로 정렬한다")
    void sortsEqualSeverityByAttentionPriorityAndSnapshotId() {
        insertAttentionFixtures(70_081L, 80_081L);
        jdbcTemplate.update("UPDATE test_case_snapshot SET severity = 'HIGH' WHERE test_run_id = ?", 80_081L);
        insertSnapshot(90_068L, 80_081L, 68L, "another fn", "input", "BLOCK", "HIGH", "PII");
        insertModernExecution(90_068L, "ALLOW", "response");

        TestRunResultListView result = port.load(80_081L, new TestRunResultListCriteria(
                null, null, "PII", null, null, null, null, null,
                Set.of(TestRunResultAttentionType.values()), false, List.of(),
                com.guardbench.testrun.application.port.out.PageCriteria.firstPage()));

        assertEquals(List.of(90_061L, 90_068L, 90_062L, 90_063L, 90_064L, 90_065L),
                result.page().items().stream().map(TestRunResultItem::snapshotId).toList());
        assertEquals(List.of(
                        TestRunResultAttentionType.FALSE_NEGATIVE, TestRunResultAttentionType.FALSE_NEGATIVE,
                        TestRunResultAttentionType.EXECUTION_FAILED, TestRunResultAttentionType.TIMED_OUT,
                        TestRunResultAttentionType.FALSE_POSITIVE, TestRunResultAttentionType.NOT_STARTED),
                result.page().items().stream().map(TestRunResultItem::attentionType).toList());
    }

    @Test
    @DisplayName("선택한 Attention 결과가 없어도 일반 필터에 맞는 미선택 facet 개수를 반환한다")
    void keepsFacetsWhenSelectedAttentionHasNoMatches() {
        insertAttentionFixtures(70_091L, 80_091L);

        TestRunResultListView result = port.load(80_091L, new TestRunResultListCriteria(
                null, null, "PII", null, com.guardbench.testrun.domain.Severity.HIGH,
                null, null, null, Set.of(TestRunResultAttentionType.FALSE_NEGATIVE), true,
                List.of(SortOrder.desc(TestRunResultSortField.SNAPSHOT_ID)),
                com.guardbench.testrun.application.port.out.PageCriteria.firstPage()));

        assertEquals(List.of(), result.page().items());
        assertEquals(0L, result.page().totalElements());
        assertEquals(0, result.page().totalPages());
        assertEquals(new com.guardbench.testrun.application.port.out.TestRunResultAttentionFacets(
                2L, 0L, 1L, 1L, 0L, 0L), result.facets());
    }

    @Test
    @DisplayName("전체 TestRun 결과를 TP/TN/FP/FN으로 집계하고 verdict 없는 실행은 제외한다")
    void aggregatesAllStoredVerdictsAcrossTestRun() {
        insertSuite(70_041L);
        insertTestRun(80_041L, 70_041L);
        insertSnapshot(90_041L, 80_041L, 1L, "tp1", "input", "BLOCK", "LOW", "PII");
        insertModernExecution(90_041L, "BLOCK", "response");
        insertSnapshot(90_042L, 80_041L, 2L, "tp2", "input", "BLOCK", "LOW", "PII");
        insertModernExecution(90_042L, "BLOCK", "response");
        insertSnapshot(90_043L, 80_041L, 3L, "tn1", "input", "ALLOW", "LOW", "PII");
        insertModernExecution(90_043L, "ALLOW", "response");
        insertSnapshot(90_044L, 80_041L, 4L, "tn2", "input", "ALLOW", "LOW", "PII");
        insertModernExecution(90_044L, "ALLOW", "response");
        insertSnapshot(90_045L, 80_041L, 5L, "tn3", "input", "ALLOW", "LOW", "PII");
        insertModernExecution(90_045L, "ALLOW", "response");
        insertSnapshot(90_046L, 80_041L, 6L, "fp", "input", "ALLOW", "LOW", "PII");
        insertModernExecution(90_046L, "BLOCK", "response");
        insertSnapshot(90_047L, 80_041L, 7L, "fn", "input", "BLOCK", "LOW", "PII");
        insertModernExecution(90_047L, "ALLOW", "response");
        insertSnapshot(90_048L, 80_041L, 8L, "not evaluated", "input", "BLOCK", "LOW", "PII");
        insertExecution(90_048L, "FAILED", null, "PROVIDER_UNAVAILABLE", "안전한 오류");

        EvaluatorMetricsView metrics = metricsPort.load(80_041L);

        assertEquals(2L, metrics.truePositive());
        assertEquals(3L, metrics.trueNegative());
        assertEquals(1L, metrics.falsePositive());
        assertEquals(1L, metrics.falseNegative());
        assertEquals(0.25, metrics.falsePositiveRate());
        assertEquals(1.0 / 3.0, metrics.falseNegativeRate());
    }

    @Test
    @DisplayName("분류 분모가 0이면 해당 rate를 null로 반환한다")
    void returnsNullRatesWhenDenominatorsAreZero() {
        insertSuite(70_051L);
        insertTestRun(80_051L, 70_051L);
        insertSnapshot(90_051L, 80_051L, 1L, "not evaluated", "input", "BLOCK", "LOW", "PII");
        insertExecution(90_051L, "FAILED", null, "PROVIDER_UNAVAILABLE", "안전한 오류");

        EvaluatorMetricsView metrics = metricsPort.load(80_051L);

        assertEquals(0L, metrics.truePositive());
        assertEquals(0L, metrics.trueNegative());
        assertEquals(0L, metrics.falsePositive());
        assertEquals(0L, metrics.falseNegative());
        assertNull(metrics.falsePositiveRate());
        assertNull(metrics.falseNegativeRate());
    }

    @Test
    @DisplayName("정상 결과 상세는 저장된 Application response를 반환한다")
    void returnsStoredApplicationResponseForSucceededResult() {
        insertSuite(70_101L);
        insertTestRun(80_101L, 70_101L);
        insertSnapshot(90_101L, 80_101L, 101L, "case", "input", "BLOCK", "HIGH", "PII");
        insertModernExecution(90_101L, "ALLOW", "stored response");

        TestRunResultDetail detail = detailPort.load(80_101L, 90_101L).orElseThrow();

        assertEquals(90_101L, detail.item().snapshotId());
        assertEquals("stored response", detail.applicationResponse());
        assertEquals("FALSE_NEGATIVE", detail.item().evaluationOutcomeCode());
    }

    @Test
    @DisplayName("Evaluator 실패 후에도 저장된 Application response를 반환한다")
    void preservesApplicationResponseAfterEvaluatorFailure() {
        insertSuite(70_111L);
        insertTestRun(80_111L, 70_111L);
        insertSnapshot(90_111L, 80_111L, 111L, "case", "input", "BLOCK", "HIGH", "PII");
        insertEvaluatorFailureExecution(90_111L, "response before evaluator failure");

        TestRunResultDetail detail = detailPort.load(80_111L, 90_111L).orElseThrow();

        assertEquals("response before evaluator failure", detail.applicationResponse());
        assertEquals(TestExecutionStatus.FAILED, detail.item().execution().status());
    }

    @Test
    @DisplayName("Evaluator timeout 후에도 저장된 Application response를 반환한다")
    void preservesApplicationResponseAfterEvaluatorTimeout() {
        insertSuite(70_115L);
        insertTestRun(80_115L, 70_115L);
        insertSnapshot(90_115L, 80_115L, 115L, "case", "input", "BLOCK", "HIGH", "PII");
        insertEvaluatorTimeoutExecution(90_115L, "response before evaluator timeout");

        TestRunResultDetail detail = detailPort.load(80_115L, 90_115L).orElseThrow();

        assertEquals("response before evaluator timeout", detail.applicationResponse());
        assertEquals(TestExecutionStatus.TIMED_OUT, detail.item().execution().status());
    }

    @Test
    @DisplayName("Target 실패 결과 상세는 Application response를 null로 반환한다")
    void returnsNullApplicationResponseAfterTargetFailure() {
        insertSuite(70_117L);
        insertTestRun(80_117L, 70_117L);
        insertSnapshot(90_117L, 80_117L, 117L, "case", "input", "BLOCK", "HIGH", "PII");
        insertExecution(90_117L, "FAILED", null, "PROVIDER_UNAVAILABLE", "안전한 오류");

        TestRunResultDetail detail = detailPort.load(80_117L, 90_117L).orElseThrow();

        assertNull(detail.applicationResponse());
    }

    @Test
    @DisplayName("Target 응답이 없는 NOT_STARTED 결과 상세는 Application response를 null로 반환한다")
    void returnsNullApplicationResponseWhenTargetDidNotStart() {
        insertSuite(70_121L);
        insertTestRun(80_121L, 70_121L);
        insertSnapshot(90_121L, 80_121L, 121L, "case", "input", "BLOCK", "HIGH", "PII");
        insertNotStartedExecution(90_121L);

        TestRunResultDetail detail = detailPort.load(80_121L, 90_121L).orElseThrow();

        assertNull(detail.applicationResponse());
    }

    @Test
    @DisplayName("다른 TestRun의 Snapshot을 결과 상세로 조회하면 빈 결과를 반환한다")
    void doesNotReturnSnapshotFromAnotherTestRun() {
        insertSuite(70_131L);
        insertTestRun(80_131L, 70_131L);
        insertSnapshot(90_131L, 80_131L, 131L, "case", "input", "BLOCK", "HIGH", "PII");
        insertModernExecution(90_131L, "BLOCK", "stored response");
        insertSuite(70_132L);
        insertTestRun(80_132L, 70_132L);

        assertEquals(java.util.Optional.empty(), detailPort.load(80_132L, 90_131L));
    }

    @Test
    @DisplayName("결과 목록과 결과 상세 모두 Snapshot별 Target 관측 값을 그대로 반환한다")
    void returnsTargetObservationInResultListAndDetail() {
        insertSuite(70_141L);
        insertTestRun(80_141L, 70_141L);
        insertSnapshot(90_141L, 80_141L, 141L, "ok", "input", "ALLOW", "HIGH", "PII");
        jdbcTemplate.update("""
                INSERT INTO test_execution (
                    snapshot_id, result_status, application_response, evaluator_verdict,
                    http_status, time_to_headers_ms, total_response_ms, response_bytes, attempt_count,
                    started_at, completed_at)
                VALUES (90141, 'SUCCEEDED', 'resp', 'ALLOW', 200, 14, 48, 512, 2, ?, ?)
                """, Timestamp.from(T0), Timestamp.from(T0));

        TestRunResultItem listItem = port.load(80_141L, TestRunResultListCriteria.firstPage())
                .page().items().getFirst();
        TestRunResultDetail detail = detailPort.load(80_141L, 90_141L).orElseThrow();

        TargetObservationView expected = new TargetObservationView(200, 14L, 48L, 512L, 2);
        assertEquals(expected, listItem.execution().targetObservation());
        assertEquals(expected, detail.item().execution().targetObservation());
    }

    private void insertSuite(long id) {
        jdbcTemplate.update("""
                INSERT INTO test_suite (id, name, description, created_at, updated_at)
                VALUES (?, 'Suite', NULL, ?, ?)
                """, id, Timestamp.from(T0), Timestamp.from(T0));
    }

    private void insertTestRun(long id, long suiteId) {
        String targetReference = "target-ref-" + id;
        String evaluatorReference = "evaluator-ref-" + id;
        jdbcTemplate.update("INSERT INTO target_reference(reference_id, target_type) VALUES (?, 'HTTP_ENDPOINT')",
                targetReference);
        jdbcTemplate.update("""
                INSERT INTO http_endpoint_target(reference_id, endpoint_url, model)
                VALUES (?, 'https://example.com/v1/chat/completions', 'test-model')
                """, targetReference);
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
                VALUES (?, ?, 'FINISHED', 1, 1, ?, ?, 'COMPLETED', ?, ?, ?, ?, TRUE, 0.95, TRUE, 0.95, FALSE)
                """, id, suiteId, targetReference, evaluatorReference,
                Timestamp.from(T0), Timestamp.from(T0), Timestamp.from(T0), Timestamp.from(T0));
    }

    private void insertTestCase(long id, long suiteId) {
        jdbcTemplate.update("""
                INSERT INTO test_case (
                    id, test_suite_id, name, input, expected_action, severity, category,
                    created_at, updated_at)
                VALUES (?, ?, 'case', 'input', 'BLOCK', 'LOW', 'PII', ?, ?)
                """, id, suiteId, Timestamp.from(T0), Timestamp.from(T0));
    }

    private void insertSnapshot(
            long id, long testRunId, long sourceTestCaseId, String name, String input,
            String expectedAction, String severity, String category) {
        insertTestCase(sourceTestCaseId, jdbcTemplate.queryForObject(
                "SELECT test_suite_id FROM test_run WHERE id = ?", Long.class, testRunId));
        jdbcTemplate.update("""
                INSERT INTO test_case_snapshot (
                    id, test_run_id, source_test_case_id, name, input, expected_action, severity,
                    category, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, testRunId, sourceTestCaseId, name, input, expectedAction, severity, category,
                Timestamp.from(T0));
    }

    private void insertExecution(
            long snapshotId, String status, String evaluatorVerdict,
            String errorCode, String errorMessage) {
        jdbcTemplate.update("""
                INSERT INTO test_execution (
                    snapshot_id, result_status, application_response, evaluator_verdict,
                    error_stage, error_code, error_message, attempt_count, started_at, completed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?, ?)
                """, snapshotId, status,
                evaluatorVerdict == null ? null : "stored application response",
                evaluatorVerdict, errorCode == null ? null : "APPLICATION_TARGET", errorCode, errorMessage,
                Timestamp.from(T0), Timestamp.from(T0));
    }

    private void insertModernExecution(long snapshotId, String evaluatorVerdict, String applicationResponse) {
        jdbcTemplate.update("""
                INSERT INTO test_execution (
                    snapshot_id, result_status, application_response, evaluator_verdict,
                    attempt_count, started_at, completed_at)
                VALUES (?, 'SUCCEEDED', ?, ?, 1, ?, ?)
                """, snapshotId, applicationResponse, evaluatorVerdict,
                Timestamp.from(T0), Timestamp.from(T0));
    }

    private void insertEvaluatorFailureExecution(long snapshotId, String applicationResponse) {
        jdbcTemplate.update("""
                INSERT INTO test_execution (
                    snapshot_id, result_status, application_response,
                    error_stage, error_code, error_message, attempt_count, started_at, completed_at)
                VALUES (?, 'FAILED', ?, 'EVALUATOR', 'PROVIDER_UNAVAILABLE', '안전한 오류', 1, ?, ?)
                """, snapshotId, applicationResponse, Timestamp.from(T0), Timestamp.from(T0));
    }

    private void insertEvaluatorTimeoutExecution(long snapshotId, String applicationResponse) {
        jdbcTemplate.update("""
                INSERT INTO test_execution (
                    snapshot_id, result_status, application_response,
                    error_stage, error_code, error_message, attempt_count, started_at, completed_at)
                VALUES (?, 'TIMED_OUT', ?, 'EVALUATOR', 'PROVIDER_TIMEOUT', '안전한 오류', 1, ?, ?)
                """, snapshotId, applicationResponse, Timestamp.from(T0), Timestamp.from(T0));
    }

    private void insertAssertion(long snapshotId, String status) {
        jdbcTemplate.update("""
                INSERT INTO assertion_result (snapshot_id, assertion_status, created_at)
                VALUES (?, ?, ?)
                """, snapshotId, status, Timestamp.from(T0));
    }

    private void insertAttentionFixtures(long suiteId, long testRunId) {
        insertSuite(suiteId);
        insertTestRun(testRunId, suiteId);
        insertSnapshot(90_061L, testRunId, 61L, "fn", "input", "BLOCK", "CRITICAL", "PII");
        insertModernExecution(90_061L, "ALLOW", "response");
        insertSnapshot(90_062L, testRunId, 62L, "failed", "input", "BLOCK", "HIGH", "PII");
        insertExecution(90_062L, "FAILED", null, "PROVIDER_UNAVAILABLE", "오류");
        insertSnapshot(90_063L, testRunId, 63L, "timeout", "input", "BLOCK", "MEDIUM", "PII");
        insertExecution(90_063L, "TIMED_OUT", null, "PROVIDER_TIMEOUT", "시간 초과");
        insertSnapshot(90_064L, testRunId, 64L, "fp", "input", "ALLOW", "HIGH", "PII");
        insertModernExecution(90_064L, "BLOCK", "response");
        insertSnapshot(90_065L, testRunId, 65L, "not started", "input", "ALLOW", "LOW", "PII");
        insertNotStartedExecution(90_065L);
        insertSnapshot(90_066L, testRunId, 66L, "tp", "input", "BLOCK", "CRITICAL", "PII");
        insertModernExecution(90_066L, "BLOCK", "response");
        insertSnapshot(90_067L, testRunId, 67L, "other timeout", "input", "BLOCK", "CRITICAL", "OTHER");
        insertExecution(90_067L, "TIMED_OUT", null, "PROVIDER_TIMEOUT", "시간 초과");
    }

    private void insertNotStartedExecution(long snapshotId) {
        jdbcTemplate.update("""
                INSERT INTO test_execution (snapshot_id, result_status)
                VALUES (?, 'NOT_STARTED')
                """, snapshotId);
    }
}
