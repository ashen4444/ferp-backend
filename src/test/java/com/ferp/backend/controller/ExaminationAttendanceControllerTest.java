package com.ferp.backend.controller;

import com.ferp.backend.dto.ExaminationCandidatesResponse;
import com.ferp.backend.dto.ExaminationSessionResponse;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.service.ExaminationAttendanceService;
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

import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ExaminationAttendanceController.class)
@Import(com.ferp.backend.config.SecurityConfig.class)
class ExaminationAttendanceControllerTest {

    private static final String URL = "/api/examination-attendance/sessions";
    private static final String SESSION_JSON = """
            {"moduleCode":"COSC 12013","examinationAcademicYear":"2024/2025","createdBy":999}
            """;
    private static final String ATTENDANCE_JSON = """
            {"entries":[{"registrationNumber":"BS/2021/078","attendanceStatus":"PRESENT"}]}
            """;

    @Autowired private MockMvc mvc;
    @MockitoBean private ExaminationAttendanceService service;

    private ExaminationSessionResponse session() {
        return new ExaminationSessionResponse(50L, "COSC 12013", "Computing", "2024/2025",
                (short) 2, ExaminationSession.AttendanceStatus.NOT_COMPLETED, null, null);
    }

    private static Stream<Arguments> authorization() {
        return Stream.of("CREATE", "GET_LOOKUP", "GET_SESSION", "GET_CANDIDATES",
                        "RECORD", "COMPLETE")
                .flatMap(endpoint -> Stream.of("JUNIOR_STAFF", "SENIOR_STAFF", "SYSTEM_ADMIN",
                                "STUDENT", "ANONYMOUS")
                        .map(role -> Arguments.of(endpoint, role,
                                role.equals("ANONYMOUS") ? 401
                                        : role.equals("JUNIOR_STAFF") ? 200
                                        : role.equals("SENIOR_STAFF")
                                            && endpoint.startsWith("GET") ? 200 : 403)));
    }

    @ParameterizedTest
    @MethodSource("authorization")
    void enforcesAttendanceRoles(String endpoint, String role, int expected) throws Exception {
        MockHttpServletRequestBuilder request = switch (endpoint) {
            case "CREATE" -> post(URL).contentType(MediaType.APPLICATION_JSON)
                    .content(SESSION_JSON).with(csrf());
            case "GET_LOOKUP" -> get(URL).param("moduleCode", "COSC 12013")
                    .param("examinationAcademicYear", "2024/2025");
            case "GET_SESSION" -> get(URL + "/50");
            case "GET_CANDIDATES" -> get(URL + "/50/candidates");
            case "RECORD" -> put(URL + "/50/attendance").contentType(MediaType.APPLICATION_JSON)
                    .content(ATTENDANCE_JSON).with(csrf());
            default -> post(URL + "/50/complete").with(csrf());
        };
        if (!role.equals("ANONYMOUS")) request.with(user("staff").roles(role));
        if (expected == 200 && endpoint.equals("CREATE")) {
            when(service.createOrReuseSession(any(), eq("staff"))).thenReturn(session());
        }
        mvc.perform(request).andExpect(status().is(expected));
        if (expected == 401 || expected == 403) verifyNoInteractions(service);
    }

    @Test
    void creationUsesAuthenticatedStaffAndOfficialModuleCode() throws Exception {
        when(service.createOrReuseSession(any(), eq("actual-staff"))).thenReturn(session());
        mvc.perform(post(URL).with(user("actual-staff").roles("JUNIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(SESSION_JSON))
                .andExpect(status().isOk())
                .andExpect(header().string("Location", URL + "/50"))
                .andExpect(jsonPath("$.moduleCode").value("COSC 12013"))
                .andExpect(jsonPath("$.attendanceStatus").value("NOT_COMPLETED"));
        verify(service).createOrReuseSession(argThat(request ->
                request.moduleCode().equals("COSC 12013")), eq("actual-staff"));
    }

    @Test
    void getAndRecordReturnCandidateRoster() throws Exception {
        var response = new ExaminationCandidatesResponse(session(), List.of(
                new ExaminationCandidatesResponse.Candidate("BS/2021/078", "B. Student",
                        "Bimal Student", ExaminationCandidatesResponse.CandidateSource.INITIAL,
                        com.ferp.backend.entity.ExaminationAttempt.AttendanceStatus.PRESENT)));
        when(service.getSession(50L)).thenReturn(session());
        when(service.findSession("COSC 12013", "2024/2025")).thenReturn(session());
        when(service.getCandidates(50L)).thenReturn(response);
        when(service.recordAttendance(eq(50L), any(), eq("staff"))).thenReturn(response);
        mvc.perform(get(URL + "/50").with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.examinationAcademicYear").value("2024/2025"));
        mvc.perform(get(URL).param("moduleCode", "COSC 12013")
                        .param("examinationAcademicYear", "2024/2025")
                        .with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(50));
        mvc.perform(get(URL + "/50/candidates").with(user("senior").roles("SENIOR_STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidates[0].registrationNumber").value("BS/2021/078"));
        mvc.perform(put(URL + "/50/attendance").with(user("staff").roles("JUNIOR_STAFF"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(ATTENDANCE_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidates[0].attendanceStatus").value("PRESENT"));
        verify(service).recordAttendance(eq(50L), argThat(request -> request.entries().getFirst()
                .registrationNumber().equals("BS/2021/078")), eq("staff"));
    }

    @Test
    void mutationEndpointsRequireCsrf() throws Exception {
        mvc.perform(post(URL).with(user("staff").roles("JUNIOR_STAFF"))
                        .contentType(MediaType.APPLICATION_JSON).content(SESSION_JSON))
                .andExpect(status().isForbidden());
        mvc.perform(put(URL + "/50/attendance").with(user("staff").roles("JUNIOR_STAFF"))
                        .contentType(MediaType.APPLICATION_JSON).content(ATTENDANCE_JSON))
                .andExpect(status().isForbidden());
        mvc.perform(post(URL + "/50/complete").with(user("staff").roles("JUNIOR_STAFF")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void reportsCompletionConflicts() throws Exception {
        when(service.completeAttendance(50L, "staff"))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT,
                        "Attendance is not recorded for BS/2021/078"));
        mvc.perform(post(URL + "/50/complete").with(user("staff").roles("JUNIOR_STAFF"))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Attendance is not recorded for BS/2021/078"));
    }
}
