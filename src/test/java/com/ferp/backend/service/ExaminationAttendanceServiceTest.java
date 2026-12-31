package com.ferp.backend.service;

import com.ferp.backend.dto.CreateExaminationSessionRequest;
import com.ferp.backend.dto.ExaminationAttendanceRequest;
import com.ferp.backend.dto.ExaminationAttendanceRequest.Entry;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.entity.RepeatMedicalRegistration;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentAnnualRegistration;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.ExaminationSessionRepository;
import com.ferp.backend.repository.RepeatMedicalRegistrationRepository;
import com.ferp.backend.repository.StudentModuleRegistrationRepository;
import com.ferp.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExaminationAttendanceServiceTest {

    @Mock private CourseModuleRepository modules;
    @Mock private ExaminationSessionRepository sessions;
    @Mock private StudentModuleRegistrationRepository originals;
    @Mock private RepeatMedicalRegistrationRepository registrations;
    @Mock private ExaminationAttemptRepository attempts;
    @Mock private UserRepository users;
    @InjectMocks private ExaminationAttendanceService service;

    private CourseModule module;
    private ExaminationSession session;
    private StudentModuleRegistration original;
    private Student student;
    private User staff;

    @BeforeEach
    void fixtures() {
        module = new CourseModule();
        ReflectionTestUtils.setField(module, "moduleId", 10L);
        module.setModuleCode("COSC 12013");
        module.setModuleName("Computing");
        module.setSemester((short) 2);
        session = new ExaminationSession();
        ReflectionTestUtils.setField(session, "id", 50L);
        session.setModule(module);
        session.setExaminationAcademicYear("2024/2025");
        session.setSemester((short) 2);
        student = new Student();
        student.setRegistrationNumber("BS/2021/078");
        student.setNameWithInitials("B. Student");
        student.setFullName("Bimal Student");
        StudentAnnualRegistration annual = new StudentAnnualRegistration();
        annual.setStudent(student);
        annual.setAcademicYear("2024/2025");
        original = new StudentModuleRegistration();
        ReflectionTestUtils.setField(original, "id", 70L);
        original.setAnnualRegistration(annual);
        original.setModule(module);
        staff = new User("junior", "hash", UserRole.JUNIOR_STAFF);
        staff.setActive(true);
        staff.setMustChangePassword(false);
    }

    private void staff() {
        when(users.findByUsername("junior")).thenReturn(Optional.of(staff));
    }

    private void lockSession() {
        when(sessions.findModuleIdById(50L)).thenReturn(Optional.of(10L));
        when(modules.findByIdForUpdate(10L)).thenReturn(Optional.of(module));
        when(sessions.findByIdForUpdate(50L)).thenReturn(Optional.of(session));
    }

    private void initialRoster() {
        when(originals.findByModule_ModuleIdAndAnnualRegistration_AcademicYearAndRegistrationStatus(
                10L, "2024/2025", StudentModuleRegistration.RegistrationStatus.ACTIVE))
                .thenReturn(List.of(original));
        when(registrations.findByExaminationSession_IdAndRegistrationStatus(
                50L, RepeatMedicalRegistration.RegistrationStatus.REGISTERED))
                .thenReturn(List.of());
    }

    @Test
    void createsAndReusesSessionWithoutCompletingAttendance() {
        staff();
        when(modules.findByModuleCode("COSC 12013")).thenReturn(Optional.of(module));
        when(modules.findByIdForUpdate(10L)).thenReturn(Optional.of(module));
        when(sessions.findByModuleAndYearForUpdate(10L, "2024/2025"))
                .thenReturn(Optional.empty(), Optional.of(session));
        when(sessions.saveAndFlush(any())).thenAnswer(call -> {
            ExaminationSession saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 50L);
            return saved;
        });
        var request = new CreateExaminationSessionRequest("cosc 12013", "2024/2025");
        var created = service.createOrReuseSession(request, "junior");
        assertEquals(ExaminationSession.AttendanceStatus.NOT_COMPLETED, created.attendanceStatus());
        assertEquals((short) 2, created.semester());
        assertNull(created.attendanceCompletedAt());
        verify(sessions).saveAndFlush(argThat(saved -> saved.getCreatedBy() == staff));
        assertEquals(50L, service.createOrReuseSession(request, "junior").id());
        verify(sessions, times(1)).saveAndFlush(any());
    }

    @Test
    void candidateRetrievalDoesNotRequirePreviousHistory() {
        when(sessions.findById(50L)).thenReturn(Optional.of(session));
        initialRoster();
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of());
        var response = service.getCandidates(50L);
        assertEquals(1, response.candidates().size());
        assertEquals("BS/2021/078", response.candidates().getFirst().registrationNumber());
        assertEquals(ExaminationAttempt.AttendanceStatus.NOT_RECORDED,
                response.candidates().getFirst().attendanceStatus());
        verify(attempts, never()).findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(any());
    }

    @Test
    void recordsInitialAttendanceWithoutResultFields() {
        staff();
        lockSession();
        initialRoster();
        when(attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(70L))
                .thenReturn(List.of());
        when(attempts.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of());
        service.recordAttendance(50L, new ExaminationAttendanceRequest(
                List.of(new Entry("BS/2021/078", "PRESENT"))), "junior");
        verify(attempts).saveAndFlush(argThat(saved ->
                saved.getAttemptNumber() == 1
                        && saved.getAttemptType() == ExaminationAttempt.AttemptType.INITIAL
                        && saved.getRepeatMedicalRegistration() == null
                        && saved.getAttendanceStatus() == ExaminationAttempt.AttendanceStatus.PRESENT
                        && saved.getCreatedBy() == staff && saved.getUpdatedBy() == staff
                        && saved.getMarks() == null && saved.getOfficialGrade() == null));
    }

    @Test
    void repeatWithMissingHistoryConflictsButRemainsVisibleInRoster() {
        RepeatMedicalRegistration repeat = new RepeatMedicalRegistration();
        ReflectionTestUtils.setField(repeat, "id", 80L);
        repeat.setStudentModuleRegistration(original);
        repeat.setExaminationSession(session);
        repeat.setRegistrationType(RepeatMedicalRegistration.RegistrationType.REPEAT);
        when(sessions.findById(50L)).thenReturn(Optional.of(session));
        when(originals.findByModule_ModuleIdAndAnnualRegistration_AcademicYearAndRegistrationStatus(
                10L, "2024/2025", StudentModuleRegistration.RegistrationStatus.ACTIVE))
                .thenReturn(List.of());
        when(registrations.findByExaminationSession_IdAndRegistrationStatus(
                50L, RepeatMedicalRegistration.RegistrationStatus.REGISTERED))
                .thenReturn(List.of(repeat));
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of());
        assertEquals(1, service.getCandidates(50L).candidates().size());
        staff();
        lockSession();
        when(attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(70L))
                .thenReturn(List.of());
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.recordAttendance(50L, new ExaminationAttendanceRequest(
                        List.of(new Entry("BS/2021/078", "ABSENT"))), "junior"));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertTrue(error.getReason().contains("BS/2021/078"));
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void completionRequiresRecordedAttendanceAndSetsMetadata() {
        staff();
        lockSession();
        initialRoster();
        ExaminationAttempt attempt = new ExaminationAttempt();
        attempt.setStudentModuleRegistration(original);
        attempt.setExaminationSession(session);
        attempt.setAttemptNumber((short) 1);
        attempt.setAttemptType(ExaminationAttempt.AttemptType.INITIAL);
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.NOT_RECORDED);
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L))
                .thenReturn(List.of(attempt));
        when(attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(70L))
                .thenReturn(List.of(attempt));
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.completeAttendance(50L, "junior"));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        when(sessions.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        var completed = service.completeAttendance(50L, "junior");
        assertEquals(ExaminationSession.AttendanceStatus.COMPLETED, completed.attendanceStatus());
        assertEquals("junior", completed.attendanceCompletedBy());
        assertNotNull(completed.attendanceCompletedAt());
    }

    @Test
    void rejectsDuplicateAndUnrecordedBatchEntriesBeforeWriting() {
        ResponseStatusException duplicate = assertThrows(ResponseStatusException.class,
                () -> service.recordAttendance(50L, new ExaminationAttendanceRequest(List.of(
                        new Entry("BS/2021/078", "PRESENT"),
                        new Entry("BS/2021/078", "ABSENT"))), "junior"));
        assertEquals(HttpStatus.BAD_REQUEST, duplicate.getStatusCode());
        ResponseStatusException unrecorded = assertThrows(ResponseStatusException.class,
                () -> service.recordAttendance(50L, new ExaminationAttendanceRequest(
                        List.of(new Entry("BS/2021/078", "NOT_RECORDED"))), "junior"));
        assertEquals(HttpStatus.BAD_REQUEST, unrecorded.getStatusCode());
        verifyNoInteractions(attempts);
    }

    @Test
    void validatesSessionSelectionAndMissingModule() {
        ResponseStatusException year = assertThrows(ResponseStatusException.class,
                () -> service.createOrReuseSession(
                        new CreateExaminationSessionRequest("COSC 12013", "2024/2026"), "junior"));
        assertEquals(HttpStatus.BAD_REQUEST, year.getStatusCode());
        ResponseStatusException code = assertThrows(ResponseStatusException.class,
                () -> service.createOrReuseSession(
                        new CreateExaminationSessionRequest("INVALID", "2024/2025"), "junior"));
        assertEquals(HttpStatus.BAD_REQUEST, code.getStatusCode());
        staff();
        when(modules.findByModuleCode("COSC 12013")).thenReturn(Optional.empty());
        ResponseStatusException absent = assertThrows(ResponseStatusException.class,
                () -> service.createOrReuseSession(
                        new CreateExaminationSessionRequest("COSC 12013", "2024/2025"), "junior"));
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
    }
}
