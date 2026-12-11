package com.guardbench.testrun.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;

import com.guardbench.testrun.application.port.out.QualityGateMetricView;
import com.guardbench.testrun.application.port.out.QualityGateMetricsView;

/** {@code quality_gate_result}를 LEFT JOIN한 목록·상세 query의 지표 컬럼을 조회 모델로 읽는다. */
final class QualityGateMetricsRowMapper {

    static final String COLUMNS = """
            qgr.assertion_pass_rate, qgr.assertion_gating,
            qgr.assertion_pass_rate_threshold, qgr.assertion_passed,
            qgr.execution_success_rate, qgr.execution_gating,
            qgr.execution_success_rate_threshold, qgr.execution_passed,
            qgr.response_receipt_rate, qgr.response_receipt_gating,
            qgr.response_receipt_rate_threshold, qgr.response_receipt_passed
            """;

    private QualityGateMetricsRowMapper() {
    }

    /** Quality Gate 결과 행이 있을 때만 호출한다. */
    static QualityGateMetricsView map(ResultSet resultSet) throws SQLException {
        return new QualityGateMetricsView(
                metric(resultSet, "assertion_pass_rate", "assertion_gating",
                        "assertion_pass_rate_threshold", "assertion_passed"),
                metric(resultSet, "execution_success_rate", "execution_gating",
                        "execution_success_rate_threshold", "execution_passed"),
                metric(resultSet, "response_receipt_rate", "response_receipt_gating",
                        "response_receipt_rate_threshold", "response_receipt_passed"));
    }

    private static QualityGateMetricView metric(
            ResultSet resultSet,
            String valueColumn,
            String gatingColumn,
            String thresholdColumn,
            String passedColumn) throws SQLException {
        return new QualityGateMetricView(
                resultSet.getObject(valueColumn, Double.class),
                resultSet.getBoolean(gatingColumn),
                resultSet.getObject(thresholdColumn, Double.class),
                resultSet.getObject(passedColumn, Boolean.class));
    }
}
