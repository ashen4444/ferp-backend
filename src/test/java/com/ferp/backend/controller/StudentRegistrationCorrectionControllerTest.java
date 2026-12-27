package com.ferp.backend.controller;

import com.ferp.backend.config.SecurityConfig;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.service.StudentRegistrationCorrectionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(StudentRegistrationCorrectionController.class)
@Import(SecurityConfig.class)
class StudentRegistrationCorrectionControllerTest {

    private static final String URL = "/api/student-annual-registrations/50/modules/100";
    private static final String JSON = """
            {"moduleCode":"ELEC 12012","registrationCategory":"OPTIONAL","createdBy":999}
            """;

    @Autowired private MockMvc mvc;
    @MockitoBean private StudentRegistrationCorrectionService service;

    private static StudentAnnualRegistrationResponse response() {
        return new StudentAnnualRegistrationResponse(50L, "EC/2021/067",
                "A. Student", "Anu Student", "2023/2024", (short) 3,
                List.of(), 0, 2, 0, 2, 0, 2);
    }

    private static Stream<Arguments> roleCases() {
        return Stream.of("PATCH", "DELETE").flatMap(method ->
                Stream.of("SENIOR_STAFF", "JUNIOR_STAFF", "SYSTEM_ADMIN",
                                "STUDENT", "ANONYMOUS")
                        .map(role -> Arguments.of(method, role,
                                role.equals("ANONYMOUS") ? 401
                                        : role.equals("SENIOR_STAFF")
                                        ? (method.equals("PATCH") ? 200 : 204) : 403)));
    }

    @ParameterizedTest
    @MethodSource("roleCases")
    void allowsOnlySeniorStaffCorrections(String method, String role, int expected)
            throws Exception {
        var request = method.equals("PATCH")
                ? patch(URL).contentType(MediaType.APPLICATION_JSON).content(JSON).with(csrf())
                : delete(URL).with(csrf());
        if (!role.equals("ANONYMOUS")) request.with(user("senior").roles(role));
        if (expected == 200) when(service.correct(eq(50L), eq(100L), any(), eq("senior")))
                .thenReturn(response());
        mvc.perform(request).andExpect(status().is(expected));
        if (expected == 401 || expected == 403) verifyNoInteractions(service);
    }

    @Test
    void patchUsesAuthenticatedStaffAndReturnsCorrectedRegistration() throws Exception {
        when(service.correct(eq(50L), eq(100L), any(), eq("actual-senior")))
                .thenReturn(response());
        mvc.perform(patch(URL).with(user("actual-senior").roles("SENIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRegisteredCredits").value(2))
                .andExpect(jsonPath("$.createdBy").doesNotExist());
        verify(service).correct(eq(50L), eq(100L), argThat(request ->
                        request.moduleCode().equals("ELEC 12012")
                                && request.registrationCategory().equals("OPTIONAL")),
                eq("actual-senior"));
    }

    @Test
    void deleteReturnsNoContent() throws Exception {
        mvc.perform(delete(URL).with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()))
                .andExpect(status().isNoContent());
        verify(service).remove(50L, 100L, "senior");
    }

    @Test
    void bothWritesRequireCsrf() throws Exception {
        mvc.perform(patch(URL).with(user("senior").roles("SENIOR_STAFF"))
                        .contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isForbidden());
        mvc.perform(delete(URL).with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void returnsConflictAndNotFoundMessages() throws Exception {
        when(service.correct(eq(50L), eq(100L), any(), eq("senior")))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT,
                        "Replacement course module is already registered"));
        doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Module registration not found"))
                .when(service).remove(50L, 100L, "senior");
        mvc.perform(patch(URL).with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Replacement course module is already registered"));
        mvc.perform(delete(URL).with(user("senior").roles("SENIOR_STAFF"))
                        .with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void studentViewingEndpointRemainsUnavailableWithoutAccountAssociation() throws Exception {
        mvc.perform(get("/api/student/me/course-module-registrations")
                        .with(user("student").roles("STUDENT")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }
}
