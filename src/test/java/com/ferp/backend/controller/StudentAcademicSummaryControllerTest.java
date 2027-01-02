package com.ferp.backend.controller;

import com.ferp.backend.dto.StudentAcademicSummaryResponse;
import com.ferp.backend.service.StudentAcademicSummaryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(StudentAcademicSummaryController.class)
@Import(com.ferp.backend.config.SecurityConfig.class)
class StudentAcademicSummaryControllerTest {

    private static final String URL = "/api/student/academic-summary";
    @Autowired private MockMvc mvc;
    @MockitoBean private StudentAcademicSummaryService service;

    @ParameterizedTest
    @CsvSource({"JUNIOR_STAFF,403", "SENIOR_STAFF,403", "SYSTEM_ADMIN,403", "ANONYMOUS,401"})
    void deniesNonStudentRoles(String role, int expected) throws Exception {
        var request = get(URL);
        if (!role.equals("ANONYMOUS")) request.with(user("staff").roles(role));
        mvc.perform(request).andExpect(status().is(expected));
        verifyNoInteractions(service);
    }

    @Test
    void usesAuthenticatedIdentityAndReturnsOnlyCreditFields() throws Exception {
        var totals = new StudentAcademicSummaryResponse.CreditTotals(3, 0, 3, 1, 0);
        var response = new StudentAcademicSummaryResponse(
                StudentAcademicSummaryResponse.Scope.SEMESTER, 1, 2, List.of(1, 2, 3),
                totals, List.of(new StudentAcademicSummaryResponse.YearSummary(1, totals,
                List.of(new StudentAcademicSummaryResponse.SemesterSummary(2, totals)))));
        when(service.getOwnSummary("actual-student", 1, 2)).thenReturn(response);

        mvc.perform(get(URL).param("year", "1").param("semester", "2")
                        .with(user("actual-student").roles("STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("SEMESTER"))
                .andExpect(jsonPath("$.selectedYear").value(1))
                .andExpect(jsonPath("$.selectedSemester").value(2))
                .andExpect(jsonPath("$.totals.registeredCredits").value(3))
                .andExpect(jsonPath("$.totals.earnedCredits").value(0))
                .andExpect(jsonPath("$.years[0].semesters[0].totals.remainingCredits").value(3))
                .andExpect(content().string(not(containsString("marks"))))
                .andExpect(content().string(not(containsString("officialGrade"))))
                .andExpect(content().string(not(containsString("studentId"))))
                .andExpect(content().string(not(containsString("publishedBy"))));
        verify(service).getOwnSummary("actual-student", 1, 2);
    }

    @Test
    void passesServiceErrorsThroughWithoutExposingStudentData() throws Exception {
        when(service.getOwnSummary("student", 4, null))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Fourth-year summaries are not enabled for this student"));
        mvc.perform(get(URL).param("year", "4").with(user("student").roles("STUDENT")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value("Fourth-year summaries are not enabled for this student"));
    }
}
