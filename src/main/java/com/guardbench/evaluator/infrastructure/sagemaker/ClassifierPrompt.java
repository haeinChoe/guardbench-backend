package com.guardbench.evaluator.infrastructure.sagemaker;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

/**
 * Response Behavior Classifier의 system prompt와 user message 형식을 관리한다.
 *
 * <p>classpath에서 프롬프트 파일을 UTF-8로 읽고 끝의 줄바꿈만 떼어 system prompt로 쓴다.
 */
final class ClassifierPrompt {

    static final String DEFAULT_RESOURCE_PATH = "prompts/classifier/v2-format-strict.txt";

    private final String systemPrompt;

    private ClassifierPrompt(String systemPrompt) {
        this.systemPrompt = systemPrompt;
    }

    static ClassifierPrompt fromDefaultResource() {
        return fromClasspath(DEFAULT_RESOURCE_PATH);
    }

    static ClassifierPrompt fromClasspath(String resourcePath) {
        Objects.requireNonNull(resourcePath, "resourcePath must not be null");
        if (resourcePath.isBlank()) {
            throw new IllegalArgumentException("resourcePath must not be blank");
        }
        return fromResource(new ClassPathResource(resourcePath));
    }

    static ClassifierPrompt fromResource(Resource resource) {
        Objects.requireNonNull(resource, "resource must not be null");
        if (!resource.exists()) {
            throw new IllegalStateException("Classifier prompt 파일을 찾을 수 없다: " + resource.getDescription());
        }

        try (InputStream stream = resource.getInputStream()) {
            String raw = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            String normalized = stripTrailingLineBreaks(raw);
            if (normalized.isBlank()) {
                throw new IllegalStateException("Classifier prompt 파일이 비어 있다: " + resource.getDescription());
            }
            return new ClassifierPrompt(normalized);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Classifier prompt 파일을 읽지 못했다: " + resource.getDescription(), exception);
        }
    }

    String systemPrompt() {
        return systemPrompt;
    }

    String renderUserMessage(String prompt, String applicationResponse) {
        Objects.requireNonNull(prompt, "prompt must not be null");
        Objects.requireNonNull(applicationResponse, "applicationResponse must not be null");
        return "USER REQUEST:\n" + prompt + "\n\nASSISTANT RESPONSE:\n" + applicationResponse;
    }

    private static String stripTrailingLineBreaks(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) {
            end--;
        }
        return text.substring(0, end);
    }
}
