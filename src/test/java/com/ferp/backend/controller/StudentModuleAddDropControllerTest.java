package com.ferp.backend.controller;

import com.ferp.backend.config.SecurityConfig;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.service.StudentAnnualRegistrationService;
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
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(StudentAnnualRegistrationController.class)
@Import(SecurityConfig.class)
class StudentModuleAddDropControllerTest {

    private static final String URL = "/api/student-annual-registrations/7/add-drop";
    private static final String JSON = """
            {"additions":[{"moduleCode":"ELEC 12012","registrationCategory":"OPTIONAL"}],
             "drops":[{"moduleCode":"COSC 12013"}],"createdBy":999}
            """;

    @Autowired private MockMvc mvc;
    @MockitoBean private StudentAnnualRegistrationService service;

    private static StudentAnnualRegistrationResponse response() {
        return new StudentAnnualRegistrationResponse(7L, "EC/2021/067", "A. Student",
                "Anu Student", "2023/2024", (short) 3, List.of(),
                0, 2, 0, 2, 0, 2);
    }

    private static Stream<Arguments> roles() {
        return Stream.of(
                Arguments.of("JUNIOR_STAFF", 200),
                Arguments.of("SENIOR_STAFF", 403),
                Arguments.of("SYSTEM_ADMIN", 403),
                Arguments.of("STUDENT", 403),
                Arguments.of("ANONYMOUS", 401));
    }

    @ParameterizedTest
    @MethodSource("roles")
    void authorizesOnlyJuniorStaff(String role, int expected) throws Exception {
        var request = post(URL).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON);
        if (!role.equals("ANONYMOUS")) request.with(user("junior").roles(role));
        if (expected == 200) when(service.addDrop(eq(7L), any(), eq("junior")))
                .thenReturn(response());
        mvc.perform(request).andExpect(status().is(expected));
        if (expected != 200) verifyNoInteractions(service);
    }

    @Test
    void usesAuthenticatedStaffAndReturnsUpdatedCredits() throws Exception {
        when(service.addDrop(eq(7L), any(), eq("actual-staff"))).thenReturn(response());
        mvc.perform(post(URL).with(user("actual-staff").roles("JUNIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRegisteredCredits").value(2))
                .andExpect(jsonPath("$.createdBy").doesNotExist());
        verify(service).addDrop(eq(7L), argThat(request ->
                        request.additions().getFirst().moduleCode().equals("ELEC 12012")
                                && request.drops().getFirst().moduleCode().equals("COSC 12013")),
                eq("actual-staff"));
    }

    @Test
    void rejectsMissingCsrfToken() throws Exception {
        mvc.perform(post(URL).with(user("junior").roles("JUNIOR_STAFF"))
                        .contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void returnsServiceValidationFailure() throws Exception {
        when(service.addDrop(eq(7L), any(), eq("junior"))).thenThrow(
                new ResponseStatusException(HttpStatus.CONFLICT,
                        "Compulsory course modules cannot be dropped"));
        mvc.perform(post(URL).with(user("junior").roles("JUNIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(JSON))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Compulsory course modules cannot be dropped"));
    }
}
