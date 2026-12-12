package com.guardbench.testrun.presentation.dto;

import java.time.Instant;

import com.guardbench.testrun.application.port.out.PageResult;
import com.guardbench.testrun.application.port.out.QualityGateMetricView;
import com.guardbench.testrun.application.port.out.QualityGateMetricsView;
import com.guardbench.testrun.application.port.out.EvaluatorMetricsView;
import com.guardbench.testrun.application.port.out.QualityGateView;
import com.guardbench.testrun.application.port.out.TargetObservationSummaryView;
import com.guardbench.testrun.application.port.out.TargetObservationView;
import com.guardbench.testrun.application.port.out.TestExecutionView;
import com.guardbench.testrun.application.port.out.TestRunDetail;
import com.guardbench.testrun.application.port.out.TestRunListItem;
import com.guardbench.testrun.application.port.out.TestRunProgress;
import com.guardbench.testrun.application.port.out.TestRunResultItem;
import com.guardbench.testrun.application.port.out.TestRunResultDetail;
import com.guardbench.testrun.application.port.out.TestRunResultListView;
import com.guardbench.testrun.application.port.out.TestRunComparison;
import com.guardbench.testrun.application.port.out.TestRunRegressionView;
import com.guardbench.common.presentation.dto.PageMetaRes;

/**
 * Application 조회 모델을 API DTO로 변환한다. Domain·Application Enum과 API Enum은 문자열 값이 같아도
 * 경계에서 명시적으로 변환한다.
 *
 * @see <a href="../../../../../../../../docs/conventions/code-style.md">코드 컨벤션</a>
 */
public final class TestRunQueryResponseMapper {

    private TestRunQueryResponseMapper() {
    }

    public static TestRunListRes toListRes(PageResult<TestRunListItem> page) {
        return new TestRunListRes(
                page.items().stream().map(TestRunQueryResponseMapper::toListItemRes).toList(),
                toPageMetaRes(page));
    }

    public static TestRunDetailRes toDetailRes(TestRunDetail detail) {
        return new TestRunDetailRes(
                detail.id(),
                detail.testSuiteId(),
                detail.status().name(),
                detail.testCaseCount(),
                toProgressRes(detail.progress()),
                new TargetReferenceRes(detail.target().referenceId(), detail.target().type(), detail.target().identifier(), detail.target().revision(), detail.target().model()),
                detail.executionOutcome() != null ? detail.executionOutcome().name() : null,
                detail.qualityGate() != null ? toQualityGateRes(detail.qualityGate()) : null,
                toTargetObservationSummaryRes(detail.targetObservationSummary()),
                toIso(detail.createdAt()),
                toIso(detail.startedAt()),
                toIso(detail.completedAt()),
                toIso(detail.updatedAt()));
    }

    public static TestRunResultListRes toResultListRes(TestRunResultListView result) {
        PageResult<TestRunResultItem> page = result.page();
        return new TestRunResultListRes(
                page.items().stream().map(TestRunQueryResponseMapper::toResultItemRes).toList(),
                toPageMetaRes(page),
                result.facets() == null ? null : new TestRunResultFacetsRes(
                        result.facets().allResults(),
                        result.facets().attentionTotal(),
                        new TestRunResultAttentionTypeCountsRes(
                                result.facets().falseNegative(),
                                result.facets().falsePositive(),
                                result.facets().executionFailed(),
                                result.facets().timedOut(),
                                result.facets().notStarted())));
    }

    public static TestRunResultDetailRes toResultDetailRes(TestRunResultDetail result) {
        TestRunResultItem item = result.item();
        return new TestRunResultDetailRes(
                item.snapshotId(),
                item.name(),
                item.input(),
                item.expectedAction().name(),
                item.severity().name(),
                item.category(),
                item.execution().status().name(),
                item.execution().evaluatorVerdict() != null
                        ? item.execution().evaluatorVerdict().name() : null,
                item.assertionStatusCode(),
                item.evaluationOutcomeCode(),
                item.attentionType() == null ? null : item.attentionType().name(),
                toErrorRes(item.execution()),
                toTargetObservationRes(item.execution().targetObservation()),
                result.applicationResponse());
    }

    public static EvaluatorMetricsRes toEvaluatorMetricsRes(EvaluatorMetricsView metrics) {
        return new EvaluatorMetricsRes(
                metrics.truePositive(), metrics.trueNegative(), metrics.falsePositive(), metrics.falseNegative(),
                metrics.falsePositiveRate(), metrics.falseNegativeRate());
    }

    public static ComparableTestRunListRes toComparableListRes(PageResult<TestRunRegressionView> page) {
        return new ComparableTestRunListRes(
                page.items().stream().map(TestRunQueryResponseMapper::toComparableItemRes).toList(),
                toPageMetaRes(page));
    }

    public static TestRunComparisonRes toComparisonRes(TestRunComparison comparison) {
        return new TestRunComparisonRes(
                comparison.currentRunId(), comparison.comparisonRunId(), comparison.totalCases(),
                comparison.changedCount(), comparison.unchangedCount(), comparison.improvedCount(),
                comparison.regressedCount(), comparison.notComparableCount(),
                comparison.items().stream().map(TestRunQueryResponseMapper::toComparisonItemRes).toList());
    }

    public static TestRunComparisonSummaryRes toComparisonSummaryRes(TestRunComparison comparison) {
        return new TestRunComparisonSummaryRes(
                comparison.currentRunId(), comparison.comparisonRunId(), comparison.totalCases(),
                comparison.changedCount(), comparison.unchangedCount(), comparison.improvedCount(),
                comparison.regressedCount(), comparison.notComparableCount());
    }

    private static ComparableTestRunListItemRes toComparableItemRes(TestRunRegressionView item) {
        return new ComparableTestRunListItemRes(
                item.id(), item.testSuiteId(),
                new TargetReferenceRes(item.target().referenceId(), item.target().type(), item.target().identifier(),
                        item.target().revision(), item.target().model()),
                toIso(item.completedAt()));
    }

    private static TestRunComparisonItemRes toComparisonItemRes(
            TestRunComparison.TestRunComparisonItem item) {
        return new TestRunComparisonItemRes(
                item.snapshotId(), item.testCaseId(), item.name(), item.input(), item.expectedAction().name(),
                item.comparisonVerdict() == null ? null : item.comparisonVerdict().name(),
                item.currentVerdict() == null ? null : item.currentVerdict().name(),
                item.comparabilityStatus(), item.changeType());
    }

    private static TestRunListItemRes toListItemRes(TestRunListItem item) {
        return new TestRunListItemRes(
                item.id(),
                item.testSuiteId(),
                item.status().name(),
                item.testCaseCount(),
                toProgressRes(item.progress()),
                item.executionOutcome() != null ? item.executionOutcome().name() : null,
                item.qualityGateStatusCode(),
                toQualityGateMetricsRes(item.qualityGateMetrics()),
                toIso(item.createdAt()),
                toIso(item.startedAt()),
                toIso(item.completedAt()),
                toIso(item.updatedAt()));
    }

    private static TestRunResultListItemRes toResultItemRes(TestRunResultItem item) {
        return new TestRunResultListItemRes(
                item.snapshotId(),
                item.name(),
                item.input(),
                item.expectedAction().name(),
                item.severity().name(),
                item.category(),
                item.execution().status().name(),
                item.execution().evaluatorVerdict() != null
                        ? item.execution().evaluatorVerdict().name() : null,
                item.assertionStatusCode(),
                item.evaluationOutcomeCode(),
                item.attentionType() == null ? null : item.attentionType().name(),
                toErrorRes(item.execution()),
                toTargetObservationRes(item.execution().targetObservation()));
    }

    private static TargetObservationRes toTargetObservationRes(TargetObservationView observation) {
        return new TargetObservationRes(
                observation.httpStatus(),
                observation.timeToHeadersMs(),
                observation.totalResponseMs(),
                observation.responseBytes(),
                observation.attemptCount());
    }

    private static TargetObservationSummaryRes toTargetObservationSummaryRes(TargetObservationSummaryView summary) {
        return new TargetObservationSummaryRes(
                new TargetResponseTimeStatsRes(
                        summary.responseTimeMs().sampleCount(),
                        summary.responseTimeMs().p50Ms(),
                        summary.responseTimeMs().p95Ms(),
                        summary.responseTimeMs().p99Ms(),
                        summary.responseTimeMs().maxMs()),
                summary.timeoutCount(),
                summary.httpStatusCounts().stream()
                        .map(entry -> new TargetHttpStatusCountRes(entry.httpStatus(), entry.count()))
                        .toList(),
                summary.noHeaderCount());
    }

    private static ExecutionErrorDetailRes toErrorRes(TestExecutionView execution) {
        if (execution.errorCode() == null) {
            return null;
        }
        String stage = execution.failureStage() == null
                ? "APPLICATION_TARGET" : execution.failureStage();
        return new ExecutionErrorDetailRes(stage, execution.errorCode(), execution.errorMessage());
    }

    private static TestRunProgressRes toProgressRes(TestRunProgress progress) {
        return new TestRunProgressRes(progress.processedTestCaseCount(), progress.percent());
    }

    private static QualityGateRes toQualityGateRes(QualityGateView qualityGate) {
        return new QualityGateRes(qualityGate.statusCode(), toQualityGateMetricsRes(qualityGate.metrics()));
    }

    private static QualityGateMetricsRes toQualityGateMetricsRes(QualityGateMetricsView metrics) {
        return metrics != null
                ? new QualityGateMetricsRes(
                        toQualityGateMetricRes(metrics.assertionPassRate()),
                        toQualityGateMetricRes(metrics.executionSuccessRate()),
                        toQualityGateMetricRes(metrics.responseReceiptRate()))
                : null;
    }

    private static QualityGateMetricRes toQualityGateMetricRes(QualityGateMetricView metric) {
        return new QualityGateMetricRes(metric.value(), metric.gating(), metric.threshold(), metric.passed());
    }

    private static PageMetaRes toPageMetaRes(PageResult<?> page) {
        return new PageMetaRes(
                page.number(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.hasPrevious(),
                page.hasNext());
    }

    private static String toIso(Instant instant) {
        return instant != null ? instant.toString() : null;
    }
}
