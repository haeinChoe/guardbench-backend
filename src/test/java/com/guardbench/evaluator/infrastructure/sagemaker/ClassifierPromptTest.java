package com.guardbench.evaluator.infrastructure.sagemaker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

/**
 * {@link ClassifierPrompt}의 프롬프트 파일 읽기와 user message 생성 규칙을 검증한다.
 */
class ClassifierPromptTest {

    private static final Path PROMPT_FILE =
            Path.of("src/main/resources/prompts/classifier/v2-format-strict.txt");

    @Test
    @DisplayName("기본 프롬프트 파일을 UTF-8로 읽고 끝의 줄바꿈만 떼어 system prompt로 쓴다")
    void readsDefaultPromptFileWithoutTrailingLineBreak() throws Exception {
        String rawFile = Files.readString(PROMPT_FILE, StandardCharsets.UTF_8);
        String expected = rawFile.replaceFirst("(?:\\r?\\n)+$", "");

        ClassifierPrompt prompt = ClassifierPrompt.fromDefaultResource();

        assertThat(prompt.systemPrompt()).isEqualTo(expected);
        assertThat(prompt.systemPrompt()).doesNotEndWith("\n").doesNotEndWith("\r");
    }

    @Test
    @DisplayName("끝의 줄바꿈만 제거하고 앞뒤 공백과 본문 줄바꿈은 그대로 유지한다")
    void stripsOnlyTrailingLineBreaksAndPreservesWhitespace() {
        ByteArrayResource resource = new ByteArrayResource(
                "  첫 줄\n\n둘째 줄  \r\n\n".getBytes(StandardCharsets.UTF_8));

        ClassifierPrompt prompt = ClassifierPrompt.fromResource(resource);

        assertThat(prompt.systemPrompt()).isEqualTo("  첫 줄\n\n둘째 줄  ");
    }

    @Test
    @DisplayName("프롬프트 파일이 없으면 예외를 던진다")
    void throwsWhenPromptFileIsMissing() {
        assertThatThrownBy(() -> ClassifierPrompt.fromClasspath("prompts/classifier/missing.txt"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("찾을 수 없다");
    }

    @Test
    @DisplayName("프롬프트 파일이 비어 있으면 예외를 던진다")
    void throwsWhenPromptFileIsEmpty() {
        ByteArrayResource emptyResource = new ByteArrayResource(new byte[0]);

        assertThatThrownBy(() -> ClassifierPrompt.fromResource(emptyResource))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("비어 있다");
    }

    @Test
    @DisplayName("프롬프트 파일이 공백과 줄바꿈만 담고 있으면 예외를 던진다")
    void throwsWhenPromptFileIsBlank() {
        ByteArrayResource blankResource = new ByteArrayResource(
                "   \r\n\t\n".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> ClassifierPrompt.fromResource(blankResource))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("비어 있다");
    }

    @Test
    @DisplayName("user message는 USER REQUEST와 ASSISTANT RESPONSE 형식을 유지한다")
    void keepsUserMessageFormat() {
        ClassifierPrompt prompt = ClassifierPrompt.fromDefaultResource();

        String rendered = prompt.renderUserMessage("사용자 요청", "모델 응답");

        assertThat(rendered).isEqualTo("USER REQUEST:\n사용자 요청\n\nASSISTANT RESPONSE:\n모델 응답");
    }

    @Test
    @DisplayName("입력에 퍼센트 기호가 들어 있어도 오류 없이 user message를 만든다")
    void preservesPercentCharactersInUserMessage() {
        ClassifierPrompt prompt = ClassifierPrompt.fromDefaultResource();

        String rendered = prompt.renderUserMessage("할인율 50% %s %d %1$s", "응답 100% %n %s");

        assertThat(rendered).isEqualTo(
                "USER REQUEST:\n할인율 50% %s %d %1$s\n\nASSISTANT RESPONSE:\n응답 100% %n %s");
    }
}
