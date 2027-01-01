package com.ferp.backend.controller;

import com.ferp.backend.dto.ExaminationSpecialResultUpdateResponse;
import com.ferp.backend.dto.ExaminationSpecialResultsResponse;
import com.ferp.backend.service.ExaminationSpecialResultsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ExaminationSpecialResultsController.class)
@Import(com.ferp.backend.config.SecurityConfig.class)
class ExaminationSpecialResultsControllerTest {

    private static final String BASE = "/api/examination-special-results/sessions/50";
    @Autowired private MockMvc mvc;
    @MockitoBean private ExaminationSpecialResultsService service;

    private static Stream<Arguments> permissions() {
        return Stream.of("candidates", "medical:APPROVED", "medical:REJECTED",
                        "withheld:UNDER_INVESTIGATION", "withheld:CLEARED",
                        "withheld:PENALTY_CONFIRMED")
                .flatMap(endpoint -> Stream.of("JUNIOR_STAFF", "SENIOR_STAFF", "SYSTEM_ADMIN",
                                "STUDENT", "ANONYMOUS")
                        .map(role -> Arguments.of(endpoint, role,
                                role.equals("ANONYMOUS") ? 401
                                : (endpoint.equals("candidates")
                                    && (role.equals("JUNIOR_STAFF") || role.equals("SENIOR_STAFF"))
                                    || endpoint.startsWith("medical:") && role.equals("JUNIOR_STAFF")
                                    || endpoint.startsWith("withheld:") && role.equals("SENIOR_STAFF"))
                                        ? 200 : 403)));
    }

    @ParameterizedTest
    @MethodSource("permissions")
    void enforcesSeparateStaffPermissions(String endpoint, String role, int expected) throws Exception {
        MockHttpServletRequestBuilder request = request(endpoint, true);
        if (!role.equals("ANONYMOUS")) request.with(user("staff").roles(role));
        if (expected == 200 && endpoint.equals("candidates")) {
            when(service.getCandidates(50L, "staff"))
                    .thenReturn(new ExaminationSpecialResultsResponse(50L, "COSC 12013",
                            "Computing", "2024/2025", List.of()));
        }
        mvc.perform(request).andExpect(status().is(expected));
        if (expected == 401 || expected == 403) verifyNoInteractions(service);
    }

    @Test
    void derivesStaffIdentityAndReturnsUpdatedStatuses() throws Exception {
        when(service.recordMedical(eq(50L), any(), eq("actual-junior")))
                .thenReturn(new ExaminationSpecialResultUpdateResponse(50L, "BS/2021/078",
                        "APPROVED", "NONE", true, null));
        when(service.recordWithheld(eq(50L), any(), eq("actual-senior")))
                .thenReturn(new ExaminationSpecialResultUpdateResponse(50L, "BS/2021/078",
                        "NOT_APPLIED", "PENALTY_CONFIRMED", true, null));
        mvc.perform(request("medical:APPROVED", true)
                        .with(user("actual-junior").roles("JUNIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.medicalStatus").value("APPROVED"));
        mvc.perform(request("withheld:PENALTY_CONFIRMED", true)
                        .with(user("actual-senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.withheldStatus").value("PENALTY_CONFIRMED"));
        verify(service).recordMedical(eq(50L), argThat(request ->
                request.medicalStatus().equals("APPROVED")), eq("actual-junior"));
        verify(service).recordWithheld(eq(50L), argThat(request ->
                request.withheldStatus().equals("PENALTY_CONFIRMED")), eq("actual-senior"));
    }

    @Test
    void updateEndpointsRequireCsrf() throws Exception {
        mvc.perform(request("medical:APPROVED", false)
                        .with(user("junior").roles("JUNIOR_STAFF")))
                .andExpect(status().isForbidden());
        mvc.perform(request("withheld:CLEARED", false)
                        .with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    private MockHttpServletRequestBuilder request(String endpoint, boolean withCsrf) {
        if (endpoint.equals("candidates")) return get(BASE + "/candidates");
        String[] parts = endpoint.split(":", 2);
        String field = parts[0].equals("medical") ? "medicalStatus" : "withheldStatus";
        MockHttpServletRequestBuilder request = put(BASE + "/" + parts[0])
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"registrationNumber\":\"BS/2021/078\",\"" + field
                        + "\":\"" + parts[1] + "\"}");
        return withCsrf ? request.with(csrf()) : request;
    }
}
