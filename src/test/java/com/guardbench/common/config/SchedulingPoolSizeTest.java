package com.guardbench.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Properties;

import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 모든 {@code @Scheduled} 메서드는 Spring Boot의 scheduling pool 하나를 함께 쓴다.
 * SQS polling은 long polling 동안 스레드를 잡으므로 pool이 메서드 수보다 작으면 다른 주기 작업이 밀린다.
 */
class SchedulingPoolSizeTest {

    @Test
    @DisplayName("application.yml의 scheduling pool 크기가 운영 코드의 @Scheduled 메서드 수 이상이다")
    void schedulingPoolSizeCoversEveryScheduledMethod() {
        List<String> scheduledMethods = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.guardbench")
                .stream()
                .flatMap(javaClass -> javaClass.getMethods().stream())
                .filter(method -> method.isAnnotatedWith(Scheduled.class))
                .map(JavaMethod::getFullName)
                .toList();

        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties properties = yaml.getObject();
        int poolSize = Integer.parseInt(properties.getProperty("spring.task.scheduling.pool.size", "1"));

        assertThat(scheduledMethods).isNotEmpty();
        assertThat(poolSize)
                .as("spring.task.scheduling.pool.size must cover %s", scheduledMethods)
                .isGreaterThanOrEqualTo(scheduledMethods.size());
    }
}
