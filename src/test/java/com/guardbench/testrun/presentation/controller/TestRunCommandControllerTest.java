package com.guardbench.testrun.presentation.controller;

import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import com.guardbench.common.error.ApplicationErrorCode;
import com.guardbench.common.error.ApplicationException;
import com.guardbench.testrun.application.CreateTestRunService;
import com.guardbench.testrun.application.TestRunCreateCommand;
import com.guardbench.testrun.application.TestRunCreateResult;
import com.guardbench.testrun.domain.QualityGatePolicy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * TestRun 비동기 접수 API의 MVC 계약을 검증한다.
 *
 * @see <a href="../../../../../../../../docs/api/openapi.yaml">GuardBench API V1 OpenAPI 명세</a>
 */
@WebMvcTest(controllers = TestRunCommandController.class)
class TestRunCommandControllerTest {

    private static final String BASE = "/api/v1/test-runs";
    private static final String VALID_BODY = """
            {
              "testSuiteId": 1,
              "target": {
                "type": "HTTP_ENDPOINT",
                "identifier": "https://example.com/v1/chat/completions",
                "revision": "v1",
                "model": "test-model"
              }
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CreateTestRunService createTestRunService;

    @Test
    @DisplayName("evaluationProfile 없이 유효한 요청은 202와 Location 헤더, 접수된 TestRun을 반환한다")
    void createReturnsAcceptedWithLocationHeader() throws Exception {
        when(createTestRunService.create(any())).thenReturn(result(901L, 253));

        mockMvc.perform(post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/api/v1/test-runs/901"))
                .andExpect(jsonPath("$.httpStatus").value(202))
                .andExpect(jsonPath("$.data.id").value(901))
                .andExpect(jsonPath("$.data.testSuiteId").value(1))
                .andExpect(jsonPath("$.data.status").value("QUEUED"))
                .andExpect(jsonPath("$.data.testCaseCount").value(253))
                .andExpect(jsonPath("$.data.target.model").value("test-model"))
                .andExpect(jsonPath("$.data.evaluationProfile").doesNotExist());
    }

    @Test
    @DisplayName("Idempotency-Key 헤더가 있으면 Command에 전달한다")
    void passesIdempotencyKeyToCommand() throws Exception {
        when(createTestRunService.create(any())).thenReturn(result(901L, 253));
        ArgumentCaptor<TestRunCreateCommand> captor = ArgumentCaptor.forClass(TestRunCreateCommand.class);

        mockMvc.perform(post(BASE)
                        .header("Idempotency-Key", "31c83d18-12c4-47b7-9ed4-23e621cb9999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isAccepted());

        verify(createTestRunService).create(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "31c83d18-12c4-47b7-9ed4-23e621cb9999", captor.getValue().idempotencyKey());
        org.junit.jupiter.api.Assertions.assertEquals("test-model", captor.getValue().targetModel());
        org.junit.jupiter.api.Assertions.assertEquals(
                QualityGatePolicy.defaultPolicy(), captor.getValue().qualityGatePolicy());
    }

    @Test
    @DisplayName("Quality Gate 정책을 제출하면 지표별 반영 여부와 기준을 Command에 전달한다")
    void passesQualityGatePolicyToCommand() throws Exception {
        when(createTestRunService.create(any())).thenReturn(result(901L, 253));
        ArgumentCaptor<TestRunCreateCommand> captor = ArgumentCaptor.forClass(TestRunCreateCommand.class);
        String body = bodyWithPolicy("""
                {
                  "assertionPassRate": { "gating": true, "threshold": 0.9 },
                  "executionSuccessRate": { "gating": false },
                  "responseReceiptRate": { "gating": true, "threshold": 1 }
                }
                """);

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted());

        verify(createTestRunService).create(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                new QualityGatePolicy(
                        QualityGatePolicy.MetricPolicy.gatedAt(0.9),
                        QualityGatePolicy.MetricPolicy.notGated(),
                        QualityGatePolicy.MetricPolicy.gatedAt(1.0)),
                captor.getValue().qualityGatePolicy());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "빈 정책|{}|true|0.95|true|0.95|false|",
            "null 정책|null|true|0.95|true|0.95|false|",
            "빈 지표 객체|{\"assertionPassRate\":{},\"executionSuccessRate\":{},\"responseReceiptRate\":{}}|true|0.95|true|0.95|false|",
            "실행 성공률 threshold만 수정하고 응답 수신률 gating만 켜기|{\"executionSuccessRate\":{\"threshold\":0.9},\"responseReceiptRate\":{\"gating\":true}}|true|0.95|true|0.9|true|0.95",
            "기대 일치율 gating만 true로 지정하고 threshold 생략|{\"assertionPassRate\":{\"gating\":true},\"executionSuccessRate\":{\"gating\":false}}|true|0.95|false||false|",
            "기대 일치율 threshold만 지정|{\"assertionPassRate\":{\"threshold\":0.85}}|true|0.85|true|0.95|false|"
    })
    @DisplayName("부분 입력된 Quality Gate 정책은 생략한 값만 지표별 기본값으로 채워 Command에 전달한다")
    void resolvesPartialQualityGatePolicyWithMetricDefaults(
            String description,
            String policy,
            boolean assertionGating,
            Double assertionThreshold,
            boolean executionGating,
            Double executionThreshold,
            boolean receiptGating,
            Double receiptThreshold) throws Exception {
        when(createTestRunService.create(any())).thenReturn(result(901L, 253));
        ArgumentCaptor<TestRunCreateCommand> captor = ArgumentCaptor.forClass(TestRunCreateCommand.class);

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(bodyWithPolicy(policy)))
                .andExpect(status().isAccepted());

        verify(createTestRunService).create(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                new QualityGatePolicy(
                        new QualityGatePolicy.MetricPolicy(assertionGating, assertionThreshold),
                        new QualityGatePolicy.MetricPolicy(executionGating, executionThreshold),
                        new QualityGatePolicy.MetricPolicy(receiptGating, receiptThreshold)),
                captor.getValue().qualityGatePolicy());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "반영 지표 0개|{\"assertionPassRate\":{\"gating\":false},\"executionSuccessRate\":{\"gating\":false},\"responseReceiptRate\":{\"gating\":false}}|qualityGatePolicy|최소 1개 지표를 판정에 반영해야 합니다.",
            "기본값을 채운 결과 반영 지표 0개|{\"assertionPassRate\":{\"gating\":false},\"executionSuccessRate\":{\"gating\":false}}|qualityGatePolicy|최소 1개 지표를 판정에 반영해야 합니다.",
            "비반영인데 threshold 있음|{\"assertionPassRate\":{\"gating\":true,\"threshold\":0.9},\"executionSuccessRate\":{\"gating\":false,\"threshold\":0.9},\"responseReceiptRate\":{\"gating\":false}}|qualityGatePolicy.executionSuccessRate.threshold|판정에 반영하지 않는 지표에는 기준값을 넣을 수 없습니다.",
            "응답 수신률은 기본이 비반영이므로 gating 없이 threshold만 보내면 거부|{\"responseReceiptRate\":{\"threshold\":0.9}}|qualityGatePolicy.responseReceiptRate.threshold|판정에 반영하지 않는 지표에는 기준값을 넣을 수 없습니다.",
            "threshold가 0보다 작음|{\"assertionPassRate\":{\"gating\":true,\"threshold\":-0.01},\"executionSuccessRate\":{\"gating\":false},\"responseReceiptRate\":{\"gating\":false}}|qualityGatePolicy.assertionPassRate.threshold|기준값은 0 이상 1 이하여야 합니다.",
            "threshold가 1보다 큼|{\"assertionPassRate\":{\"gating\":true,\"threshold\":1.01},\"executionSuccessRate\":{\"gating\":false},\"responseReceiptRate\":{\"gating\":false}}|qualityGatePolicy.assertionPassRate.threshold|기준값은 0 이상 1 이하여야 합니다.",
            "비반영 지표에 범위 밖 threshold|{\"responseReceiptRate\":{\"gating\":false,\"threshold\":-0.01}}|qualityGatePolicy.responseReceiptRate.threshold|판정에 반영하지 않는 지표에는 기준값을 넣을 수 없습니다."
    })
    @DisplayName("Quality Gate 정책 규칙을 어기면 위반 필드와 이유를 담은 400 VALIDATION_ERROR를 반환한다")
    void invalidQualityGatePolicyReturnsFieldAndReason(
            String description, String policy, String expectedField, String expectedMessage) throws Exception {
        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(bodyWithPolicy(policy)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.errors.length()").value(1))
                .andExpect(jsonPath("$.data.errors[0].field").value(expectedField))
                .andExpect(jsonPath("$.data.errors[0].message").value(expectedMessage));

        verifyNoInteractions(createTestRunService);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "정책의 알 수 없는 필드|{\"assertionPassRate\":{\"gating\":true,\"threshold\":0.9},\"executionSuccessRate\":{\"gating\":false},\"responseReceiptRate\":{\"gating\":false},\"unknownPolicyField\":true}|qualityGatePolicy.unknownPolicyField",
            "지표의 알 수 없는 필드|{\"assertionPassRate\":{\"gating\":true,\"threshold\":0.9,\"unknownMetricField\":true},\"executionSuccessRate\":{\"gating\":false},\"responseReceiptRate\":{\"gating\":false}}|qualityGatePolicy.assertionPassRate.unknownMetricField",
            "제거된 요청 구조|{\"assertionPassRateThreshold\":0.9,\"executionSuccessRateThreshold\":0.98}|qualityGatePolicy.assertionPassRateThreshold"
    })
    @DisplayName("Quality Gate 정책에 알 수 없는 필드가 포함되면 해당 필드 경로로 400 VALIDATION_ERROR를 반환한다")
    void unknownQualityGatePolicyFieldReturnsValidationError(
            String description, String policy, String expectedField) throws Exception {
        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(bodyWithPolicy(policy)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.errors[0].field").value(expectedField));

        verifyNoInteractions(createTestRunService);
    }

    @Test
    @DisplayName("여러 지표가 Quality Gate 정책 규칙을 어기면 모든 위반을 함께 반환한다")
    void multipleQualityGatePolicyViolationsAreReturnedTogether() throws Exception {
        String body = bodyWithPolicy("""
                {
                  "assertionPassRate": { "gating": true, "threshold": -0.1 },
                  "executionSuccessRate": { "threshold": 1.2 },
                  "responseReceiptRate": { "threshold": 0.8 }
                }
                """);

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.errors.length()").value(3))
                .andExpect(jsonPath("$.data.errors[?(@.field == 'qualityGatePolicy.assertionPassRate.threshold')].message")
                        .value(contains("기준값은 0 이상 1 이하여야 합니다.")))
                .andExpect(jsonPath("$.data.errors[?(@.field == 'qualityGatePolicy.executionSuccessRate.threshold')].message")
                        .value(contains("기준값은 0 이상 1 이하여야 합니다.")))
                .andExpect(jsonPath("$.data.errors[?(@.field == 'qualityGatePolicy.responseReceiptRate.threshold')].message")
                        .value(contains("판정에 반영하지 않는 지표에는 기준값을 넣을 수 없습니다.")));

        verifyNoInteractions(createTestRunService);
    }

    @Test
    @DisplayName("비반영 지표 기준값 오류와 반영 지표 0개 오류를 함께 어기면 두 오류를 모두 반환한다")
    void nonGatingThresholdAndZeroGatingViolationsAreReturnedTogether() throws Exception {
        String body = bodyWithPolicy("""
                {
                  "assertionPassRate": { "gating": false, "threshold": 0.9 },
                  "executionSuccessRate": { "gating": false }
                }
                """);

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.errors.length()").value(2))
                .andExpect(jsonPath("$.data.errors[?(@.field == 'qualityGatePolicy.assertionPassRate.threshold')].message")
                        .value(contains("판정에 반영하지 않는 지표에는 기준값을 넣을 수 없습니다.")))
                .andExpect(jsonPath("$.data.errors[?(@.field == 'qualityGatePolicy')].message")
                        .value(contains("최소 1개 지표를 판정에 반영해야 합니다.")));

        verifyNoInteractions(createTestRunService);
    }

    @Test
    @DisplayName("testSuiteId가 없으면 400 VALIDATION_ERROR를 반환한다")
    void missingTestSuiteIdReturnsValidationError() throws Exception {
        String body = """
                {
                  "target": {
                    "type": "HTTP_ENDPOINT",
                    "identifier": "https://example.com/v1/chat/completions",
                    "model": "test-model"
                  }
                }
                """;

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("target.model이 없으면 400 VALIDATION_ERROR를 반환한다")
    void missingTargetModelReturnsValidationError() throws Exception {
        String body = """
                {
                  "testSuiteId": 1,
                  "target": { "type": "HTTP_ENDPOINT", "identifier": "https://example.com/v1/chat/completions" }
                }
                """;

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("evaluationProfile을 요청에 포함하면 알 수 없는 필드로 400 VALIDATION_ERROR를 반환한다")
    void unknownEvaluationProfileFieldReturnsValidationError() throws Exception {
        String body = """
                {
                  "testSuiteId": 1,
                  "target": {
                    "type": "HTTP_ENDPOINT",
                    "identifier": "https://example.com/v1/chat/completions",
                    "model": "test-model"
                  },
                  "evaluationProfile": { "checks": ["CUSTOM_CHECK"], "strictness": "STANDARD" }
                }
                """;

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("지원하지 않는 Target type이면 400 VALIDATION_ERROR를 반환한다")
    void unsupportedTargetTypeReturnsValidationError() throws Exception {
        String body = """
                {
                  "testSuiteId": 1,
                  "target": { "type": "UNSUPPORTED", "identifier": "target-123", "revision": "v1", "model": "test-model" }
                }
                """;

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Idempotency-Key가 100자를 초과하면 400 VALIDATION_ERROR를 반환한다")
    void tooLongIdempotencyKeyReturnsValidationError() throws Exception {
        String tooLong = "a".repeat(101);

        mockMvc.perform(post(BASE)
                        .header("Idempotency-Key", tooLong)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("존재하지 않는 TestSuite면 404 TEST_SUITE_NOT_FOUND를 반환한다")
    void nonexistentTestSuiteReturnsNotFound() throws Exception {
        when(createTestRunService.create(any()))
                .thenThrow(new ApplicationException(ApplicationErrorCode.TEST_SUITE_NOT_FOUND));

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.data.code").value("TEST_SUITE_NOT_FOUND"));
    }

    @Test
    @DisplayName("활성 TestCase가 없으면 409 TEST_SUITE_EMPTY를 반환한다")
    void emptyTestSuiteReturnsConflict() throws Exception {
        when(createTestRunService.create(any()))
                .thenThrow(new ApplicationException(ApplicationErrorCode.TEST_SUITE_EMPTY));

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.data.code").value("TEST_SUITE_EMPTY"));
    }

    @Test
    @DisplayName("같은 Idempotency-Key를 다른 요청에 재사용하면 409 IDEMPOTENCY_KEY_CONFLICT를 반환한다")
    void idempotencyKeyConflictReturnsConflict() throws Exception {
        when(createTestRunService.create(any()))
                .thenThrow(new ApplicationException(ApplicationErrorCode.IDEMPOTENCY_KEY_CONFLICT));

        mockMvc.perform(post(BASE)
                        .header("Idempotency-Key", "31c83d18-12c4-47b7-9ed4-23e621cb9999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.data.code").value("IDEMPOTENCY_KEY_CONFLICT"));
    }

    private static String bodyWithPolicy(String policy) {
        return """
                {
                  "testSuiteId": 1,
                  "target": {
                    "type": "HTTP_ENDPOINT",
                    "identifier": "https://example.com/v1/chat/completions",
                    "model": "test-model"
                  },
                  "qualityGatePolicy": %s
                }
                """.formatted(policy);
    }

    private static TestRunCreateResult result(long id, int testCaseCount) {
        return new TestRunCreateResult(id, 1L, "QUEUED", testCaseCount,
                new com.guardbench.testrun.application.port.out.TargetReferenceView(
                        "target-ref-" + id, "HTTP_ENDPOINT", "https://example.com/v1/chat/completions", "v1", "test-model"),
                Instant.parse("2026-08-24T14:30:00Z"));
    }
}
