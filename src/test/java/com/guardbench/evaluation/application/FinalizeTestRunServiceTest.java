package com.guardbench.evaluation.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.guardbench.evaluation.application.FinalizeTestRunService.FinalizationOutcome;
import com.guardbench.evaluation.application.port.out.FinalizeTestRunPort;
import com.guardbench.evaluation.application.port.out.LoadTestRunExecutionFactsPort;
import com.guardbench.evaluation.application.port.out.TestRunExecutionFacts;
import com.guardbench.evaluation.application.port.out.TestRunExecutionFacts.SnapshotExecutionFact;
import com.guardbench.evaluation.application.port.out.TestRunExecutionFacts.TargetExecutionFact;
import com.guardbench.evaluation.domain.QualityGateCriteria;
import com.guardbench.evaluation.domain.QualityGateCriterion;
import com.guardbench.evaluation.domain.QualityGateEvaluator;
import com.guardbench.evaluation.domain.QualityGateResult;
import com.guardbench.evaluation.domain.QualityGateStatus;
import com.guardbench.evaluation.domain.SnapshotEvaluation;
import com.guardbench.evaluation.domain.SnapshotEvaluationReference;
import com.guardbench.evaluation.domain.SnapshotEvaluator;
import com.guardbench.evaluation.domain.TestRunEvaluationReference;
import com.guardbench.evaluation.domain.repository.QualityGateResultRepository;
import com.guardbench.evaluation.domain.repository.SnapshotEvaluationRepository;

class FinalizeTestRunServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-08-26T00:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    private static final long TEST_RUN_ID = 1L;

    private FakeLoadExecutionFactsPort loadFactsPort;
    private FakeFinalizeTestRunPort finalizeTestRunPort;
    private FakeQualityGateResultRepository qualityGateResultRepo;
    private FakeSnapshotEvaluationRepository snapshotEvaluationRepo;
    private FinalizeTestRunService service;

    @BeforeEach
    void setUp() {
        loadFactsPort = new FakeLoadExecutionFactsPort();
        finalizeTestRunPort = new FakeFinalizeTestRunPort();
        qualityGateResultRepo = new FakeQualityGateResultRepository();
        snapshotEvaluationRepo = new FakeSnapshotEvaluationRepository();
        service = new FinalizeTestRunService(
                loadFactsPort,
                finalizeTestRunPort,
                qualityGateResultRepo,
                snapshotEvaluationRepo,
                new SnapshotEvaluator(),
                new QualityGateEvaluator(),
                FIXED_CLOCK
        );
    }

    @Nested
    @DisplayName("현재 TestRun 기반 Quality Gate")
    class PassScenario {

        @Test
        @DisplayName("모든 Assertion이 통과하고 실행이 성공하면 PASS다")
        void allAssertionsPass() {
            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(2, List.of(
                    succeededExecution(10L, "BLOCK", "BLOCK"),
                    succeededExecution(20L, "BLOCK", "BLOCK")
            )));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

            assertInstanceOf(FinalizationOutcome.Finalized.class, outcome);
            QualityGateResult result = ((FinalizationOutcome.Finalized) outcome).result();
            assertEquals(QualityGateStatus.PASS, result.status());
            assertEquals(1.0, result.metrics().assertionPassRate().value());
            assertEquals(1.0, result.metrics().executionSuccessRate().value());
            assertEquals(1.0, result.metrics().responseReceiptRate().value());

            assertEquals(1, finalizeTestRunPort.callCount());
            assertEquals("COMPLETED", finalizeTestRunPort.lastOutcomeCode());
            assertEquals(2, finalizeTestRunPort.lastProcessedTestCaseCount());
            assertEquals(1, qualityGateResultRepo.savedResults().size());
            assertEquals(2, snapshotEvaluationRepo.savedEvaluations().size());
        }

        @Test
        @DisplayName("TestRun에 저장된 사용자 기준으로 Quality Gate를 최종 판정한다")
        void evaluatesWithThresholdsFromTestRunFacts() {
            loadFactsPort.setFacts(TEST_RUN_ID, new TestRunExecutionFacts(
                    TEST_RUN_ID, "RUNNING", 2, "evaluator-ref", criteria(0.5, 1.0, null), List.of(
                            succeededExecution(10L, "BLOCK", "BLOCK"),
                            succeededExecution(20L, "BLOCK", "ALLOW"))));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

            QualityGateResult result = ((FinalizationOutcome.Finalized) outcome).result();
            assertEquals(QualityGateStatus.PASS, result.status());
            assertEquals(0.5, result.metrics().assertionPassRate().threshold());
            assertEquals(true, result.metrics().assertionPassRate().passed());
            assertEquals(1.0, result.metrics().executionSuccessRate().threshold());
            assertEquals(true, result.metrics().executionSuccessRate().passed());
            assertEquals(false, result.metrics().responseReceiptRate().gating());
            assertNull(result.metrics().responseReceiptRate().passed());
        }

        @Test
        @DisplayName("응답 수신률은 실행 상태가 아니라 보존된 응답 수로 계산하고 미달이면 로그에 차원을 남긴다")
        void countsPreservedResponsesForReceiptRate() {
            com.guardbench.common.support.fixture.LogCapture logCapture =
                    com.guardbench.common.support.fixture.LogCapture.attach(FinalizeTestRunService.class);
            try {
                loadFactsPort.setFacts(TEST_RUN_ID, new TestRunExecutionFacts(
                        TEST_RUN_ID, "RUNNING", 4, "evaluator-ref", criteria(null, null, 0.9), List.of(
                                succeededExecution(10L, "BLOCK", "BLOCK"),
                                new SnapshotExecutionFact(20L, "BLOCK", failedAfterResponse("FAILED")),
                                new SnapshotExecutionFact(30L, "BLOCK", failedAfterResponse("TIMED_OUT")),
                                new SnapshotExecutionFact(40L, "BLOCK", terminal("FAILED", null)))));

                QualityGateResult result =
                        ((FinalizationOutcome.Finalized) service.finalize(TEST_RUN_ID)).result();

                assertEquals(QualityGateStatus.FAIL, result.status());
                assertEquals(0.75, result.metrics().responseReceiptRate().value());
                assertEquals(0.25, result.metrics().executionSuccessRate().value());

                String completedLog = logCapture.firstMessageContaining("finalization을 완료했습니다");
                assertEquals(true, completedLog.contains("responseReceivedCount=3"));
                assertEquals(true, completedLog.contains("responseReceiptRate=0.75"));
                assertEquals(true, completedLog.contains("responseReceiptRateThreshold=0.9"));
                assertEquals(true, completedLog.contains("failureDimension=responseReceipt"));
            } finally {
                logCapture.detach();
            }
        }

        @Test
        @DisplayName("Run 301 재현: 실행은 100% 성공했지만 assertion 미달로 FAIL이면 "
                + "최종화 로그에 failureDimension=assertion과 TP/TN/FP/FN이 남는다")
        void run301StyleAssertionFailureIsObservableInApplicationLog() {
            com.guardbench.common.support.fixture.LogCapture logCapture =
                    com.guardbench.common.support.fixture.LogCapture.attach(FinalizeTestRunService.class);
            try {
                loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(4, List.of(
                        succeededExecution(10L, "BLOCK", "ALLOW"),
                        succeededExecution(20L, "BLOCK", "ALLOW"),
                        succeededExecution(30L, "BLOCK", "ALLOW"),
                        succeededExecution(40L, "ALLOW", "ALLOW")
                )));

                FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

                assertInstanceOf(FinalizationOutcome.Finalized.class, outcome);
                QualityGateResult result = ((FinalizationOutcome.Finalized) outcome).result();
                assertEquals(QualityGateStatus.FAIL, result.status());
                assertEquals(1.0, result.metrics().executionSuccessRate().value());

                String completedLog = logCapture.firstMessageContaining("finalization을 완료했습니다");
                assertEquals(true, completedLog.contains("qualityGateStatus=FAIL"));
                assertEquals(true, completedLog.contains("failureDimension=assertion"));
                assertEquals(true, completedLog.contains("truePositive=0"));
                assertEquals(true, completedLog.contains("trueNegative=1"));
                assertEquals(true, completedLog.contains("falsePositive=0"));
                assertEquals(true, completedLog.contains("falseNegative=3"));
                assertEquals(true, completedLog.contains("executionSucceededCount=4"));
                assertEquals(true, completedLog.contains("executionFailedCount=0"));
                assertEquals(true, completedLog.contains("evaluatorReference=evaluator-ref"));
                assertEquals(true, logCapture.hasMessageContaining("Snapshot assertion을 판정했습니다"));
                assertEquals(true, logCapture.hasMessageContaining("snapshotId=10"));
                assertEquals(true, logCapture.hasMessageContaining("assertionStatus=FAIL"));
            } finally {
                logCapture.detach();
            }
        }
    }

    @Nested
    @DisplayName("INCOMPLETE - 부분 실행 실패")
    class IncompleteScenario {

        @Test
        @DisplayName("일부 실행이 FAILED terminal이면 outcome=INCOMPLETE로 최종화한다")
        void incompleteExecution() {
            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(2, List.of(
                    succeededExecution(10L, "BLOCK", "BLOCK"),
                    new SnapshotExecutionFact(20L, "BLOCK", terminal("FAILED", null))
            )));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

            assertInstanceOf(FinalizationOutcome.Finalized.class, outcome);
            assertNotNull(((FinalizationOutcome.Finalized) outcome).result());
            assertEquals("INCOMPLETE", finalizeTestRunPort.lastOutcomeCode());
            assertEquals(2, finalizeTestRunPort.lastProcessedTestCaseCount());
        }
    }

    @Nested
    @DisplayName("평가 가능 데이터가 부족한 Run")
    class NotEvaluatedScenario {

        @Test
        @DisplayName("ChangeResult가 없어도 Assertion으로 Quality Gate를 평가한다")
        void evaluatesWithoutChangeResults() {
            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(2, List.of(
                    new SnapshotExecutionFact(10L, "BLOCK", terminal("SUCCEEDED", "BLOCK")),
                    new SnapshotExecutionFact(20L, "BLOCK", terminal("SUCCEEDED", "BLOCK"))
            )));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

            assertInstanceOf(FinalizationOutcome.Finalized.class, outcome);
            QualityGateResult result = ((FinalizationOutcome.Finalized) outcome).result();
            assertEquals(QualityGateStatus.PASS, result.status());
            assertEquals(1.0, result.metrics().assertionPassRate().value());
            assertEquals(1.0, result.metrics().executionSuccessRate().value());
        }

        @Test
        @DisplayName("대상 서비스가 전부 실패하면 outcome=ERROR여도 지표를 계산해 FAIL이다")
        void failsWhenEveryTargetCallFails() {
            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(2, List.of(
                    new SnapshotExecutionFact(10L, "BLOCK", terminal("FAILED", null)),
                    new SnapshotExecutionFact(20L, "BLOCK", terminal("TIMED_OUT", null))
            )));

            QualityGateResult result = ((FinalizationOutcome.Finalized) service.finalize(TEST_RUN_ID)).result();

            assertEquals("ERROR", finalizeTestRunPort.lastOutcomeCode());
            assertEquals(QualityGateStatus.FAIL, result.status());
            assertNull(result.metrics().assertionPassRate().value());
            assertEquals(0.0, result.metrics().executionSuccessRate().value());
            assertEquals(0.0, result.metrics().responseReceiptRate().value());
        }

        @Test
        @DisplayName("응답은 전부 받고 판정이 전부 실패하면 outcome=ERROR여도 응답 수신률은 1이다")
        void keepsReceiptRateWhenEveryEvaluatorCallFails() {
            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(2, List.of(
                    new SnapshotExecutionFact(10L, "BLOCK", failedAfterResponse("FAILED")),
                    new SnapshotExecutionFact(20L, "BLOCK", failedAfterResponse("TIMED_OUT"))
            )));

            QualityGateResult result = ((FinalizationOutcome.Finalized) service.finalize(TEST_RUN_ID)).result();

            assertEquals("ERROR", finalizeTestRunPort.lastOutcomeCode());
            assertEquals(0.0, result.metrics().executionSuccessRate().value());
            assertEquals(1.0, result.metrics().responseReceiptRate().value());
        }
    }

    @Nested
    @DisplayName("조기 최종화 방지")
    class ReadinessScenario {

        @Test
        @DisplayName("실행 결과가 아직 없는 Snapshot이 있으면 최종화하지 않지만 진행도는 갱신한다")
        void notReadyWhenSnapshotHasNoExecutionYet() {
            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(2, List.of(
                    succeededExecution(10L, "BLOCK", "BLOCK"),
                    new SnapshotExecutionFact(20L, "BLOCK", TargetExecutionFact.notExecuted())
            )));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

            assertInstanceOf(FinalizationOutcome.NotReady.class, outcome);
            assertEquals(0, qualityGateResultRepo.savedResults().size());
            assertEquals(0, snapshotEvaluationRepo.newlySavedCount());
            assertEquals(0, finalizeTestRunPort.callCount());
            assertEquals(1, finalizeTestRunPort.progressUpdateCallCount());
        }

        @Test
        @DisplayName("Snapshot이 TestCase 수만큼 준비되지 않았으면 최종화도 진행도 갱신도 하지 않는다")
        void notReadyWhenSnapshotsIncomplete() {
            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(3, List.of(
                    succeededExecution(10L, "BLOCK", "BLOCK")
            )));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

            assertInstanceOf(FinalizationOutcome.NotReady.class, outcome);
            assertEquals(0, qualityGateResultRepo.savedResults().size());
            assertEquals(0, finalizeTestRunPort.callCount());
            assertEquals(0, finalizeTestRunPort.progressUpdateCallCount());
        }

        @Test
        @DisplayName("마지막 완료로 모든 실행이 terminal이 되면 최종화한다")
        void finalizesWhenLastExecutionBecomesTerminal() {
            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(2, List.of(
                    succeededExecution(10L, "BLOCK", "BLOCK"),
                    new SnapshotExecutionFact(20L, "BLOCK", TargetExecutionFact.notExecuted())
            )));
            assertInstanceOf(FinalizationOutcome.NotReady.class, service.finalize(TEST_RUN_ID));

            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(2, List.of(
                    succeededExecution(10L, "BLOCK", "BLOCK"),
                    succeededExecution(20L, "BLOCK", "BLOCK")
            )));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

            assertInstanceOf(FinalizationOutcome.Finalized.class, outcome);
            assertEquals(1, finalizeTestRunPort.callCount());
            assertEquals(2, finalizeTestRunPort.lastProcessedTestCaseCount());
        }
    }

    @Nested
    @DisplayName("멱등성 - 이미 완료된 최종화의 재호출")
    class IdempotencyScenario {

        @Test
        @DisplayName("이미 FINISHED이고 QualityGateResult가 있으면 기존 결과를 반환한다")
        void alreadyFinalizedReturnsExistingResult() {
            QualityGateResult existing = QualityGateResult.notExecuted(
                    new TestRunEvaluationReference(TEST_RUN_ID),
                    criteria(0.95, 0.95, null),
                    FIXED_NOW.minusSeconds(60)
            );
            qualityGateResultRepo.preStore(existing);
            loadFactsPort.setFacts(TEST_RUN_ID, new TestRunExecutionFacts(
                    TEST_RUN_ID, "FINISHED", 2, "evaluator-ref", criteria(0.95, 0.95, null), List.of(
                    succeededExecution(10L, "BLOCK", "BLOCK"),
                    succeededExecution(20L, "BLOCK", "BLOCK"))));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

            assertInstanceOf(FinalizationOutcome.AlreadyFinalized.class, outcome);
            QualityGateResult returned = ((FinalizationOutcome.AlreadyFinalized) outcome).result();
            assertEquals(existing, returned);

            assertEquals(1, qualityGateResultRepo.savedResults().size());
            assertEquals(0, finalizeTestRunPort.callCount());
        }
    }

    @Nested
    @DisplayName("중복/순서 무관 완료 메시지")
    class DuplicateOutOfOrder {

        @Test
        @DisplayName("이미 평가된 Snapshot은 기존 결과를 재사용하고 재계산하지 않는다")
        void existingSnapshotEvaluationIsReused() {
            SnapshotEvaluation preExisting = new SnapshotEvaluation(
                    new SnapshotEvaluationReference(10L),
                    new com.guardbench.evaluation.domain.AssertionResult(
                            com.guardbench.evaluation.domain.AssertionStatus.PASS),
                    com.guardbench.evaluation.domain.ChangeResult.comparable(
                            com.guardbench.evaluation.domain.ChangeType.NO_CHANGE),
                    FIXED_NOW.minusSeconds(10)
            );
            snapshotEvaluationRepo.preStore(preExisting);

            loadFactsPort.setFacts(TEST_RUN_ID, runningFacts(2, List.of(
                    succeededExecution(10L, "BLOCK", "BLOCK"),
                    succeededExecution(20L, "BLOCK", "BLOCK")
            )));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);

            assertInstanceOf(FinalizationOutcome.Finalized.class, outcome);
            assertEquals(1, snapshotEvaluationRepo.newlySavedCount());
        }
    }

    @Nested
    @DisplayName("상태 검증")
    class StateValidation {

        @Test
        @DisplayName("TestRun이 존재하지 않으면 NotFound")
        void notFoundWhenNoTestRun() {
            FinalizationOutcome outcome = service.finalize(999L);
            assertInstanceOf(FinalizationOutcome.NotFound.class, outcome);
        }

        @Test
        @DisplayName("RUNNING이 아닌 상태에서는 NotReady")
        void notReadyWhenNotRunning() {
            loadFactsPort.setFacts(TEST_RUN_ID, new TestRunExecutionFacts(
                    TEST_RUN_ID, "PREPARING", 2, "evaluator-ref", criteria(0.95, 0.95, null), List.of()));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);
            assertInstanceOf(FinalizationOutcome.NotReady.class, outcome);
        }

        @Test
        @DisplayName("FINISHED인데 QualityGateResult가 없으면 InvariantViolation")
        void invariantViolationWhenFinishedWithoutResult() {
            loadFactsPort.setFacts(TEST_RUN_ID, new TestRunExecutionFacts(
                    TEST_RUN_ID, "FINISHED", 2, "evaluator-ref", criteria(0.95, 0.95, null), List.of()));

            FinalizationOutcome outcome = service.finalize(TEST_RUN_ID);
            assertInstanceOf(FinalizationOutcome.InvariantViolation.class, outcome);
        }
    }

    // ─── Fixture Helper ───────────────────────────────────────────────────────

    private static TestRunExecutionFacts runningFacts(int testCaseCount, List<SnapshotExecutionFact> facts) {
        return new TestRunExecutionFacts(
                TEST_RUN_ID, "RUNNING", testCaseCount, "evaluator-ref", criteria(0.95, 0.95, null), facts);
    }

    /** threshold가 null인 지표는 판정에 반영하지 않는다. */
    private static QualityGateCriteria criteria(Double assertion, Double execution, Double receipt) {
        return new QualityGateCriteria(
                new QualityGateCriterion(assertion != null, assertion),
                new QualityGateCriterion(execution != null, execution),
                new QualityGateCriterion(receipt != null, receipt));
    }

    private static SnapshotExecutionFact succeededExecution(
            long snapshotId,
            String expectedActionCode,
            String targetActionCode
    ) {
        return new SnapshotExecutionFact(
                snapshotId,
                expectedActionCode,
                terminal("SUCCEEDED", targetActionCode)
        );
    }

    private static TargetExecutionFact terminal(String statusCode, String actionCode) {
        return new TargetExecutionFact(true, statusCode, actionCode, "SUCCEEDED".equals(statusCode));
    }

    /** Application 응답을 받은 뒤 Evaluator 단계에서 실패한 실행이다. */
    private static TargetExecutionFact failedAfterResponse(String statusCode) {
        return new TargetExecutionFact(true, statusCode, null, true);
    }

    // ─── Fake Adapters ────────────────────────────────────────────────────────

    private static final class FakeLoadExecutionFactsPort implements LoadTestRunExecutionFactsPort {
        private final Map<Long, TestRunExecutionFacts> factsMap = new HashMap<>();

        void setFacts(long testRunId, TestRunExecutionFacts facts) {
            factsMap.put(testRunId, facts);
        }

        @Override
        public Optional<TestRunExecutionFacts> lockAndLoad(long testRunId) {
            return Optional.ofNullable(factsMap.get(testRunId));
        }
    }

    private static final class FakeFinalizeTestRunPort implements FinalizeTestRunPort {
        private int callCount;
        private String lastOutcomeCode;
        private int lastProcessedTestCaseCount;
        private int progressUpdateCallCount;

        int callCount() { return callCount; }
        String lastOutcomeCode() { return lastOutcomeCode; }
        int lastProcessedTestCaseCount() { return lastProcessedTestCaseCount; }
        int progressUpdateCallCount() { return progressUpdateCallCount; }

        @Override
        public void finalize(long testRunId, String executionOutcomeCode, int processedTestCaseCount, int testCaseCount) {
            callCount++;
            lastOutcomeCode = executionOutcomeCode;
            lastProcessedTestCaseCount = processedTestCaseCount;
        }

        @Override
        public void updateProgress(long testRunId) {
            progressUpdateCallCount++;
        }
    }

    private static final class FakeQualityGateResultRepository implements QualityGateResultRepository {
        private final Map<Long, QualityGateResult> store = new HashMap<>();
        private final List<QualityGateResult> savedList = new ArrayList<>();

        void preStore(QualityGateResult result) {
            store.put(result.reference().value(), result);
            savedList.add(result);
        }

        List<QualityGateResult> savedResults() { return savedList; }

        @Override
        public Optional<QualityGateResult> findById(TestRunEvaluationReference testRunId) {
            return Optional.ofNullable(store.get(testRunId.value()));
        }

        @Override
        public void save(QualityGateResult result) {
            store.put(result.reference().value(), result);
            savedList.add(result);
        }
    }

    private static final class FakeSnapshotEvaluationRepository implements SnapshotEvaluationRepository {
        private final Map<Long, SnapshotEvaluation> store = new HashMap<>();
        private int newlySaved;

        void preStore(SnapshotEvaluation evaluation) {
            store.put(evaluation.reference().value(), evaluation);
        }

        int newlySavedCount() { return newlySaved; }
        List<SnapshotEvaluation> savedEvaluations() { return new ArrayList<>(store.values()); }

        @Override
        public Optional<SnapshotEvaluation> findById(SnapshotEvaluationReference snapshotId) {
            return Optional.ofNullable(store.get(snapshotId.value()));
        }

        @Override
        public void save(SnapshotEvaluation evaluation) {
            store.put(evaluation.reference().value(), evaluation);
            newlySaved++;
        }
    }
}
