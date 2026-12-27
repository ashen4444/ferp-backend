package com.ferp.backend.controller;

import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.service.StudentAnnualRegistrationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(StudentAnnualRegistrationController.class)
@Import(com.ferp.backend.config.SecurityConfig.class)
class StudentAnnualRegistrationControllerTest {

    private static final String URL = "/api/student-annual-registrations";
    private static final String JSON = """
            {"registrationNumber":"EC/2021/067","academicYear":"2023/2024",
             "academicLevel":3,"createdBy":999,
             "modules":[{"moduleCode":"COSC 12013","registrationCategory":"COMPULSORY"}]}
            """;

    @Autowired private MockMvc mvc;
    @MockitoBean private StudentAnnualRegistrationService service;

    private static StudentAnnualRegistrationResponse response() {
        return new StudentAnnualRegistrationResponse(7L, "EC/2021/067",
                "A. Student", "Anu Student", "2023/2024", (short) 3,
                List.of(), 0, 0, 0, 0, 0, 0);
    }

    private static Stream<Arguments> authorization() {
        return Stream.of("POST", "GET_LIST", "GET_ONE").flatMap(endpoint ->
                Stream.of("JUNIOR_STAFF", "SENIOR_STAFF", "SYSTEM_ADMIN",
                                "STUDENT", "ANONYMOUS")
                        .map(role -> {
                            int expected = role.equals("ANONYMOUS") ? 401
                                    : role.equals("JUNIOR_STAFF") ?
                                    (endpoint.equals("POST") ? 201 : 200)
                                    : role.equals("SENIOR_STAFF") && !endpoint.equals("POST")
                                    ? 200 : 403;
                            return Arguments.of(endpoint, role, expected);
                        }));
    }

    @ParameterizedTest
    @MethodSource("authorization")
    void enforcesStaffRoles(String endpoint, String role, int expected) throws Exception {
        MockHttpServletRequestBuilder request = switch (endpoint) {
            case "POST" -> post(URL).contentType(MediaType.APPLICATION_JSON)
                    .content(JSON).with(csrf());
            case "GET_LIST" -> get(URL).param("registrationNumber", "EC/2021/067");
            default -> get(URL + "/7");
        };
        if (!role.equals("ANONYMOUS")) request.with(user("junior").roles(role));
        if (endpoint.equals("POST") && expected == 201) {
            when(service.create(any(), eq("junior"))).thenReturn(response());
        }
        mvc.perform(request).andExpect(status().is(expected));
        if (expected == 401 || expected == 403) verifyNoInteractions(service);
    }

    @Test
    void creationUsesAuthenticatedUsernameAndReturnsLocation() throws Exception {
        when(service.create(any(), eq("actual-staff"))).thenReturn(response());
        mvc.perform(post(URL).with(user("actual-staff").roles("JUNIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", URL + "/7"))
                .andExpect(jsonPath("$.registrationNumber").value("EC/2021/067"))
                .andExpect(jsonPath("$.createdBy").doesNotExist());
        verify(service).create(argThat(request ->
                request.registrationNumber().equals("EC/2021/067")
                        && request.modules().getFirst().moduleCode().equals("COSC 12013")),
                eq("actual-staff"));
    }

    @Test
    void postRequiresCsrfToken() throws Exception {
        mvc.perform(post(URL).with(user("junior").roles("JUNIOR_STAFF"))
                        .contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void getRoutesReturnResponses() throws Exception {
        when(service.getById(7L, false)).thenReturn(response());
        when(service.getById(7L, true)).thenReturn(response());
        when(service.getByRegistrationNumber("EC/2021/067", false))
                .thenReturn(List.of(response()));
        when(service.getByRegistrationNumber("EC/2021/067", true))
                .thenReturn(List.of(response()));
        mvc.perform(get(URL + "/7").with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.academicYear").value("2023/2024"));
        mvc.perform(get(URL).param("registrationNumber", "EC/2021/067")
                        .with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].registrationNumber").value("EC/2021/067"));
        mvc.perform(get(URL + "/7").param("includeDropped", "true")
                        .with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk());
        mvc.perform(get(URL).param("registrationNumber", "EC/2021/067")
                        .param("includeDropped", "true")
                        .with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk());
    }

    @Test
    void reportsValidationNotFoundAndConflict() throws Exception {
        when(service.create(any(), anyString())).thenThrow(
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid academic year"));
        when(service.getById(99L, false)).thenThrow(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Annual registration not found"));
        when(service.getByRegistrationNumber("EC/2021/067", false)).thenThrow(
                new ResponseStatusException(HttpStatus.CONFLICT, "Registration conflict"));
        mvc.perform(post(URL).with(user("junior").roles("JUNIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid academic year"));
        mvc.perform(get(URL + "/99").with(user("junior").roles("JUNIOR_STAFF")))
                .andExpect(status().isNotFound());
        mvc.perform(get(URL).param("registrationNumber", "EC/2021/067")
                        .with(user("junior").roles("JUNIOR_STAFF")))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsMalformedRequestBody() throws Exception {
        mvc.perform(post(URL).with(user("junior").roles("JUNIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.replace("\"academicLevel\":3", "\"academicLevel\":\"bad\"")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
