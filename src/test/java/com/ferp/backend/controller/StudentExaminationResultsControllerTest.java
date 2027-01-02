package com.ferp.backend.controller;

import com.ferp.backend.dto.StudentExaminationResultsResponse;
import com.ferp.backend.service.StudentExaminationResultsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(StudentExaminationResultsController.class)
@Import(com.ferp.backend.config.SecurityConfig.class)
class StudentExaminationResultsControllerTest {

    private static final String URL = "/api/student/examination-results";
    @Autowired private MockMvc mvc;
    @MockitoBean private StudentExaminationResultsService service;

    @ParameterizedTest
    @CsvSource({"JUNIOR_STAFF,403", "SENIOR_STAFF,403", "SYSTEM_ADMIN,403", "ANONYMOUS,401"})
    void deniesAdministrativeAndAnonymousAccess(String role, int expected) throws Exception {
        var request = get(URL);
        if (!role.equals("ANONYMOUS")) request.with(user("staff").roles(role));
        mvc.perform(request).andExpect(status().is(expected));
        verifyNoInteractions(service);
    }

    @Test
    void usesAuthenticatedIdentityAndReturnsOnlyDisplayFields() throws Exception {
        var row = new StudentExaminationResultsResponse.ResultRow("COSC 12013",
                "Fundamentals of Computing", (short) 2, "Ordinary Repeat",
                "2022/2023", "WH", "With-held");
        var response = new StudentExaminationResultsResponse(List.of(1, 2, 3), List.of(
                new StudentExaminationResultsResponse.YearResults(1, List.of(
                        new StudentExaminationResultsResponse.SemesterResults(2, List.of(row))))));
        when(service.getOwnResults("actual-student", 1, 2)).thenReturn(response);
        mvc.perform(get(URL).param("year", "1").param("semester", "2")
                        .with(user("actual-student").roles("STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.years[0].semesters[0].results[0].moduleCode")
                        .value("COSC 12013"))
                .andExpect(jsonPath("$.years[0].semesters[0].results[0].courseModuleName")
                        .value("Fundamentals of Computing"))
                .andExpect(jsonPath("$.years[0].semesters[0].results[0].attempt").value(2))
                .andExpect(jsonPath("$.years[0].semesters[0].results[0].examinationAcademicYear")
                        .value("2022/2023"))
                .andExpect(jsonPath("$.years[0].semesters[0].results[0].marks").doesNotExist())
                .andExpect(jsonPath("$.years[0].semesters[0].results[0].calculatedGrade")
                        .doesNotExist())
                .andExpect(jsonPath("$.years[0].semesters[0].results[0].officialGrade")
                        .doesNotExist())
                .andExpect(content().string(not(containsString("A+"))))
                .andExpect(content().string(not(containsString("publishedBy"))));
        verify(service).getOwnResults("actual-student", 1, 2);
    }

    @Test
    void returnsControlledErrorForUnlinkedStudent() throws Exception {
        when(service.getOwnResults("student", null, null))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Student academic record is not linked to this account"));
        mvc.perform(get(URL).with(user("student").roles("STUDENT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Student academic record is not linked to this account"));
    }
}
