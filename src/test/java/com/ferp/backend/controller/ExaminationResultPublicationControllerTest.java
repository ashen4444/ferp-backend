package com.ferp.backend.controller;

import com.ferp.backend.dto.ExaminationPublicationConfirmationResponse;
import com.ferp.backend.dto.ExaminationPublicationReviewResponse;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.service.ExaminationResultPublicationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ExaminationResultPublicationController.class)
@Import(com.ferp.backend.config.SecurityConfig.class)
class ExaminationResultPublicationControllerTest {

    private static final String BASE = "/api/examination-results/sessions/50";
    @Autowired private MockMvc mvc;
    @MockitoBean private ExaminationResultPublicationService service;

    private static Stream<Arguments> permissions() {
        return Stream.of("preview", "publish").flatMap(endpoint ->
                Stream.of("JUNIOR_STAFF", "SENIOR_STAFF", "SYSTEM_ADMIN", "STUDENT", "ANONYMOUS")
                        .map(role -> Arguments.of(endpoint, role,
                                role.equals("ANONYMOUS") ? 401
                                : (role.equals("SENIOR_STAFF")
                                    || role.equals("JUNIOR_STAFF") && endpoint.equals("preview"))
                                        ? 200 : 403)));
    }

    @ParameterizedTest
    @MethodSource("permissions")
    void enforcesStaffPermissions(String endpoint, String role, int expected) throws Exception {
        MockHttpServletRequestBuilder request = endpoint.equals("preview")
                ? get(BASE + "/publication-preview") : post(BASE + "/publish").with(csrf());
        if (!role.equals("ANONYMOUS")) request.with(user("staff").roles(role));
        if (expected == 200 && endpoint.equals("preview")) {
            when(service.preview(50L, "staff")).thenReturn(review());
        } else if (expected == 200) {
            when(service.publish(50L, "staff"))
                    .thenReturn(new ExaminationPublicationConfirmationResponse(50L, 2, 1,
                            "PUBLISHED", "staff", Instant.parse("2025-01-01T00:00:00Z")));
        }
        mvc.perform(request).andExpect(status().is(expected));
        if (expected == 401 || expected == 403) verifyNoInteractions(service);
    }

    @Test
    void returnsReviewAndAttributesPublicationToAuthenticatedSenior() throws Exception {
        when(service.preview(50L, "junior")).thenReturn(review());
        when(service.publish(50L, "senior"))
                .thenReturn(new ExaminationPublicationConfirmationResponse(50L, 2, 1,
                        "PUBLISHED", "senior", Instant.parse("2025-01-01T00:00:00Z")));
        mvc.perform(get(BASE + "/publication-preview")
                        .with(user("junior").roles("JUNIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canPublish").value(true));
        mvc.perform(post(BASE + "/publish").with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishedCount").value(2))
                .andExpect(jsonPath("$.publishedBy").value("senior"));
        verify(service).publish(50L, "senior");
    }

    @Test
    void publishRequiresCsrfAndReturnsConflictWithoutChangingResults() throws Exception {
        mvc.perform(post(BASE + "/publish").with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
        when(service.publish(50L, "senior"))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Missing WH marks"));
        mvc.perform(post(BASE + "/publish").with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Missing WH marks"));
    }

    private ExaminationPublicationReviewResponse review() {
        return new ExaminationPublicationReviewResponse(50L, "COSC 12013", "Computing",
                "2024/2025", (short) 2, ExaminationSession.AttendanceStatus.COMPLETED,
                3, 2, 1, 2, 0, 1, 1, 1, 0, 0, true, "UNPUBLISHED",
                List.of(), List.of());
    }
}
