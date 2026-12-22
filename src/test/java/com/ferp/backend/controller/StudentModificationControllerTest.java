package com.ferp.backend.controller;

import com.ferp.backend.service.StudentModificationService;
import com.ferp.backend.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(StudentModificationController.class)
@Import(SecurityConfig.class)
class StudentModificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StudentModificationService service;

    private static final String BODY = """
            {
              "student": {
                "registrationNumber": "BS/2021/085",
                "nameWithInitials": "A. Silva",
                "fullName": "Amal Silva",
                "universityEmail": "amal@stu.kln.ac.lk",
                "phoneNumber": "0773000085"
              },
              "degreeProgrammeId": 2,
              "intakeAcademicYear": "2021/2022"
            }
            """;

    @Test
    void juniorStaffCanModifyStudent() throws Exception {
        when(service.updateStudent(eq(1L), any(), eq(2L), eq("2021/2022")))
                .thenReturn(new StudentModificationService.StudentModificationResult(
                        1L, "BS/2021/085", "A. Silva", "Amal Silva",
                        "amal@stu.kln.ac.lk", "0773000085", 2L, "2021/2022", true));

        mockMvc.perform(put("/api/students/1")
                        .with(user("junior").roles("JUNIOR_STAFF"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationNumber").value("BS/2021/085"))
                .andExpect(jsonPath("$.fourthYearDisplayEnabled").value(true));
    }

    @ParameterizedTest
    @CsvSource({
            "SENIOR_STAFF,403",
            "SYSTEM_ADMIN,403",
            "STUDENT,403",
            "PASSWORD_CHANGE_REQUIRED,403"
    })
    void otherRolesCannotModifyStudent(String authority, int statusCode) throws Exception {
        mockMvc.perform(put("/api/students/1")
                        .with(user("other").authorities(() ->
                                authority.equals("PASSWORD_CHANGE_REQUIRED")
                                        ? authority : "ROLE_" + authority))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().is(statusCode));
        verifyNoInteractions(service);
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(put("/api/students/1")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void csrfIsRequired() throws Exception {
        mockMvc.perform(put("/api/students/1")
                        .with(user("junior").roles("JUNIOR_STAFF"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void fullRequestIsRequired() throws Exception {
        when(service.updateStudent(eq(1L), isNull(), eq(2L), isNull()))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Student information is required"));
        mockMvc.perform(put("/api/students/1")
                        .with(user("junior").roles("JUNIOR_STAFF"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"degreeProgrammeId\":2}"))
                .andExpect(status().isBadRequest());
    }
}
