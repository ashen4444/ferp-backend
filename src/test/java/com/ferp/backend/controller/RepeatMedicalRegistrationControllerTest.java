package com.ferp.backend.controller;

import com.ferp.backend.dto.RepeatMedicalRegistrationResponse;
import com.ferp.backend.service.RepeatMedicalRegistrationService;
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

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(RepeatMedicalRegistrationController.class)
@Import(com.ferp.backend.config.SecurityConfig.class)
class RepeatMedicalRegistrationControllerTest {

    private static final String URL = "/api/repeat-medical-registrations";
    private static final String JSON = """
            {"registrationNumber":"BS/2021/078","examinationAcademicYear":"2024/2025",
             "semester":2,"createdBy":999,
             "modules":[{"moduleCode":"COSC 12013","registrationType":"REPEAT"}]}
            """;

    @Autowired private MockMvc mvc;
    @MockitoBean private RepeatMedicalRegistrationService service;

    private static Stream<Arguments> authorization() {
        return Stream.of("POST", "GET_REGISTRATIONS", "GET_ATTEMPTS").flatMap(endpoint ->
                Stream.of("JUNIOR_STAFF", "SENIOR_STAFF", "SYSTEM_ADMIN", "STUDENT", "ANONYMOUS")
                        .map(role -> {
                            int expected = role.equals("ANONYMOUS") ? 401
                                    : role.equals("JUNIOR_STAFF") ? (endpoint.equals("POST") ? 201 : 200)
                                    : role.equals("SENIOR_STAFF") && !endpoint.equals("POST") ? 200 : 403;
                            return Arguments.of(endpoint, role, expected);
                        }));
    }

    @ParameterizedTest
    @MethodSource("authorization")
    void enforcesRoles(String endpoint, String role, int expected) throws Exception {
        MockHttpServletRequestBuilder request = switch (endpoint) {
            case "POST" -> post(URL).contentType(MediaType.APPLICATION_JSON).content(JSON).with(csrf());
            case "GET_REGISTRATIONS" -> get(URL).param("registrationNumber", "BS/2021/078");
            default -> get(URL + "/previous-attempts")
                    .param("registrationNumber", "BS/2021/078").param("moduleCode", "COSC 12013");
        };
        if (!role.equals("ANONYMOUS")) request.with(user("staff").roles(role));
        mvc.perform(request).andExpect(status().is(expected));
        if (expected == 401 || expected == 403) verifyNoInteractions(service);
    }

    @Test
    void createUsesAuthenticatedStaffAndReturnsSafeResponse() throws Exception {
        var response = new RepeatMedicalRegistrationResponse(7L, "BS/2021/078", "B. Student",
                "Bimal Student", "COSC 12013", "Computing", "2024/2025", (short) 2,
                com.ferp.backend.entity.RepeatMedicalRegistration.RegistrationType.REPEAT,
                com.ferp.backend.entity.RepeatMedicalRegistration.RegistrationStatus.REGISTERED,
                "actual-staff", Instant.parse("2026-01-01T00:00:00Z"));
        when(service.create(any(), eq("actual-staff"))).thenReturn(List.of(response));
        mvc.perform(post(URL).with(user("actual-staff").roles("JUNIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].registrationType").value("REPEAT"))
                .andExpect(jsonPath("$[0].createdBy").value("actual-staff"))
                .andExpect(jsonPath("$[0].marks").doesNotExist());
        verify(service).create(argThat(request -> request.registrationNumber().equals("BS/2021/078")
                && request.modules().getFirst().registrationType().equals("REPEAT")), eq("actual-staff"));
    }

    @Test
    void postRequiresCsrfToken() throws Exception {
        mvc.perform(post(URL).with(user("staff").roles("JUNIOR_STAFF"))
                        .contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void getRoutesAndValidationErrors() throws Exception {
        when(service.getByRegistrationNumber("BS/2021/078")).thenReturn(List.of());
        when(service.getPreviousAttempts("BS/2021/078", "COSC 12013")).thenReturn(List.of());
        mvc.perform(get(URL).param("registrationNumber", "BS/2021/078")
                        .with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get(URL + "/previous-attempts").param("registrationNumber", "BS/2021/078")
                        .param("moduleCode", "COSC 12013").with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        when(service.getByRegistrationNumber("BS/2021/099"))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found"));
        mvc.perform(get(URL).param("registrationNumber", "BS/2021/099")
                        .with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Student not found"));
    }

    @Test
    void malformedJsonIsRejectedBeforeService() throws Exception {
        mvc.perform(post(URL).with(user("staff").roles("JUNIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.replace("\"semester\":2", "\"semester\":\"bad\"")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
