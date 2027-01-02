package com.ferp.backend.controller;

import com.ferp.backend.dto.ExaminationMarksCorrectionPreviewResponse;
import com.ferp.backend.dto.ExaminationMarksCorrectionResponse;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.service.ExaminationMarksCorrectionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ExaminationMarksCorrectionController.class)
@Import(com.ferp.backend.config.SecurityConfig.class)
class ExaminationMarksCorrectionControllerTest {

    private static final String BASE = "/api/examination-results/sessions/50";
    private static final String PREVIEW_JSON = """
            {"registrationNumber":"BS/2021/078","proposedMarks":63}
            """;
    private static final String CORRECT_JSON = """
            {"registrationNumber":"BS/2021/078","newMarks":63,"expectedOldMarks":74}
            """;
    @Autowired private MockMvc mvc;
    @MockitoBean private ExaminationMarksCorrectionService service;

    private static Stream<Arguments> permissions() {
        return Stream.of("preview", "correct").flatMap(endpoint ->
                Stream.of("SENIOR_STAFF", "JUNIOR_STAFF", "SYSTEM_ADMIN", "STUDENT", "ANONYMOUS")
                        .map(role -> Arguments.of(endpoint, role,
                                role.equals("ANONYMOUS") ? 401
                                        : role.equals("SENIOR_STAFF") ? 200 : 403)));
    }

    @ParameterizedTest
    @MethodSource("permissions")
    void restrictsBothOperationsToSeniorStaff(String endpoint, String role, int expected)
            throws Exception {
        MockHttpServletRequestBuilder request = request(endpoint, true);
        if (!role.equals("ANONYMOUS")) request.with(user("staff").roles(role));
        mvc.perform(request).andExpect(status().is(expected));
        if (expected == 401 || expected == 403) verifyNoInteractions(service);
    }

    @Test
    void forwardsAuthenticatedSeniorAndReturnsOldAndNewValues() throws Exception {
        when(service.preview(eq(50L), any(), eq("actual-senior")))
                .thenReturn(new ExaminationMarksCorrectionPreviewResponse(50L, "BS/2021/078",
                        "COSC 12013", "Computing", "2024/2025", (short) 1,
                        ExaminationAttempt.AttemptType.INITIAL, new BigDecimal("74.00"),
                        new BigDecimal("63"), "A", "B+", "B+",
                        ExaminationAttempt.PublicationStatus.PUBLISHED,
                        ExaminationAttempt.WithheldStatus.NONE));
        when(service.correct(eq(50L), any(), eq("actual-senior")))
                .thenReturn(new ExaminationMarksCorrectionResponse(50L, "BS/2021/078",
                        new BigDecimal("74.00"), "A", new BigDecimal("63"), "B+", "B+",
                        true, ExaminationAttempt.PublicationStatus.PUBLISHED,
                        "actual-senior", Instant.parse("2025-01-01T00:00:00Z")));
        mvc.perform(request("preview", true).with(user("actual-senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.previousMarks").value(74))
                .andExpect(jsonPath("$.proposedOfficialGrade").value("B+"));
        mvc.perform(request("correct", true).with(user("actual-senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correctedOfficialGrade").value("B+"))
                .andExpect(jsonPath("$.publicationStatus").value("PUBLISHED"));
        verify(service).correct(eq(50L), argThat(item ->
                item.expectedOldMarks().compareTo(new BigDecimal("74")) == 0),
                eq("actual-senior"));
    }

    @Test
    void csrfProtectsPreviewAndCorrectionAndReturnsStaleConflict() throws Exception {
        mvc.perform(request("preview", false).with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isForbidden());
        mvc.perform(request("correct", false).with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
        when(service.correct(eq(50L), any(), eq("senior")))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT,
                        "Examination marks changed since the correction preview"));
        mvc.perform(request("correct", true).with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Examination marks changed since the correction preview"));
    }

    private MockHttpServletRequestBuilder request(String endpoint, boolean withCsrf) {
        MockHttpServletRequestBuilder request = endpoint.equals("preview")
                ? post(BASE + "/marks-correction-preview")
                    .contentType(MediaType.APPLICATION_JSON).content(PREVIEW_JSON)
                : patch(BASE + "/marks-correction")
                    .contentType(MediaType.APPLICATION_JSON).content(CORRECT_JSON);
        return withCsrf ? request.with(csrf()) : request;
    }
}
