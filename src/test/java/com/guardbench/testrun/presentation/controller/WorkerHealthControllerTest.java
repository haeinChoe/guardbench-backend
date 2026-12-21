package com.guardbench.testrun.presentation.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.guardbench.common.presentation.HealthController;
import com.guardbench.testrun.application.messaging.WorkerQueueReadiness;

class WorkerHealthControllerTest {

    @Nested
    @WebMvcTest(controllers = WorkerHealthController.class, properties = "guardbench.worker.enabled=true")
    class WorkerEnabled {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private WorkerQueueReadiness readiness;

        @Test
        @DisplayName("세 queue를 모두 읽지 않았으면 빈 본문 503을 반환한다")
        void returns503WhenNotReady() throws Exception {
            when(readiness.isReady()).thenReturn(false);

            mockMvc.perform(get("/health/worker"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(content().string(""));
        }

        @Test
        @DisplayName("세 queue를 모두 읽었으면 빈 본문 200을 반환한다")
        void returns200WhenReady() throws Exception {
            when(readiness.isReady()).thenReturn(true);

            mockMvc.perform(get("/health/worker"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(""));
        }
    }

    @Nested
    @WebMvcTest(controllers = {WorkerHealthController.class, HealthController.class},
            properties = "guardbench.worker.enabled=false")
    class WorkerDisabled {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private WorkerQueueReadiness readiness;

        @Test
        @DisplayName("Worker가 꺼져 있으면 /health/worker 주소가 없다")
        void workerHealthDoesNotExist() throws Exception {
            mockMvc.perform(get("/health/worker"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Worker가 꺼져 있어도 /health는 그대로 200이다")
        void healthStillWorks() throws Exception {
            mockMvc.perform(get("/health"))
                    .andExpect(status().isOk());
        }
    }
}
