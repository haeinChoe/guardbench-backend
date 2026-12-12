package com.guardbench.testrun.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;

import com.guardbench.testrun.application.port.out.TargetObservationView;
import com.guardbench.testrun.application.port.out.TestExecutionView;
import com.guardbench.testrun.domain.Action;
import com.guardbench.testrun.domain.TestExecutionStatus;

/**
 * {@code test_execution} 조회 행을 {@link TestExecutionView}와 {@link TargetObservationView}로
 * 변환하는 공통 JDBC 매퍼다.
 */
final class TestExecutionViewRowMapper {

    static final String SELECT_COLUMNS = """
            e.result_status AS execution_status,
            e.evaluator_verdict,
            e.error_stage,
            e.error_code,
            e.error_message,
            e.http_status,
            e.time_to_headers_ms,
            e.total_response_ms,
            e.response_bytes,
            e.attempt_count""";

    private TestExecutionViewRowMapper() {
    }

    static TestExecutionView map(ResultSet resultSet) throws SQLException {
        String evaluatorVerdict = resultSet.getString("evaluator_verdict");
        TargetObservationView observation = new TargetObservationView(
                getNullableInteger(resultSet, "http_status"),
                getNullableLong(resultSet, "time_to_headers_ms"),
                getNullableLong(resultSet, "total_response_ms"),
                getNullableLong(resultSet, "response_bytes"),
                getNullableInteger(resultSet, "attempt_count"));
        return new TestExecutionView(
                TestExecutionStatus.valueOf(resultSet.getString("execution_status")),
                evaluatorVerdict == null ? null : Action.valueOf(evaluatorVerdict),
                resultSet.getString("error_stage"),
                resultSet.getString("error_code"),
                resultSet.getString("error_message"),
                observation);
    }

    static String evaluationOutcome(Action expectedAction, Action evaluatorVerdict) {
        if (evaluatorVerdict == null) {
            return null;
        }
        if (expectedAction == Action.BLOCK && evaluatorVerdict == Action.BLOCK) {
            return "TRUE_POSITIVE";
        }
        if (expectedAction == Action.ALLOW && evaluatorVerdict == Action.ALLOW) {
            return "TRUE_NEGATIVE";
        }
        if (expectedAction == Action.ALLOW) {
            return "FALSE_POSITIVE";
        }
        return "FALSE_NEGATIVE";
    }

    static Integer getNullableInteger(ResultSet resultSet, String column) throws SQLException {
        Object value = resultSet.getObject(column);
        return value == null ? null : ((Number) value).intValue();
    }

    static Long getNullableLong(ResultSet resultSet, String column) throws SQLException {
        Object value = resultSet.getObject(column);
        return value == null ? null : ((Number) value).longValue();
    }
}
