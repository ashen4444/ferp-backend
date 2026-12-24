package com.ferp.backend.controller;

import com.ferp.backend.config.SecurityConfig;
import com.ferp.backend.service.FourthYearDisplayService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(FourthYearDisplayController.class)
@Import(SecurityConfig.class)
class FourthYearDisplayControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FourthYearDisplayService service;

    @Test
    void juniorStaffCanEnableAndDisable() throws Exception {
        when(service.updateDisplay(1L, true)).thenReturn(
                new FourthYearDisplayService.FourthYearDisplayResult(1L, "BS/2021/084", true));
        when(service.updateDisplay(1L, false)).thenReturn(
                new FourthYearDisplayService.FourthYearDisplayResult(1L, "BS/2021/084", false));

        for (boolean enabled : new boolean[]{true, false}) {
            mockMvc.perform(patch("/api/students/1/fourth-year-display")
                            .with(user("junior").roles("JUNIOR_STAFF"))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"enabled\":" + enabled + "}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(1))
                    .andExpect(jsonPath("$.registrationNumber").value("BS/2021/084"))
                    .andExpect(jsonPath("$.fourthYearDisplayEnabled").value(enabled));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"SENIOR_STAFF", "SYSTEM_ADMIN", "STUDENT"})
    void otherRolesAreForbidden(String role) throws Exception {
        mockMvc.perform(patch("/api/students/1/fourth-year-display")
                        .with(user("other").roles(role))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void unauthenticatedRequestIsUnauthorized() throws Exception {
        mockMvc.perform(patch("/api/students/1/fourth-year-display")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void csrfIsRequired() throws Exception {
        mockMvc.perform(patch("/api/students/1/fourth-year-display")
                        .with(user("junior").roles("JUNIOR_STAFF"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"enabled\":null}", "{\"enabled\":\"invalid\"}", "{\"enabled\":\"true\"}", "{\"enabled\":1}"})
    void invalidValueIsRejected(String body) throws Exception {
        mockMvc.perform(patch("/api/students/1/fourth-year-display")
                        .with(user("junior").roles("JUNIOR_STAFF"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void missingBodyIsRejected() throws Exception {
        mockMvc.perform(patch("/api/students/1/fourth-year-display")
                        .with(user("junior").roles("JUNIOR_STAFF"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void nonexistentStudentReturnsNotFound() throws Exception {
        when(service.updateDisplay(999L, true)).thenThrow(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found"));

        mockMvc.perform(patch("/api/students/999/fourth-year-display")
                        .with(user("junior").roles("JUNIOR_STAFF"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isNotFound());
    }
}
