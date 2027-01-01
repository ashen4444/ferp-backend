package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationMedicalDecisionRequest;
import com.ferp.backend.dto.ExaminationWithheldDecisionRequest;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentAnnualRegistration;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.ExaminationSessionRepository;
import com.ferp.backend.repository.StudentRepository;
import com.ferp.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExaminationSpecialResultsServiceTest {

    @Mock private ExaminationSessionRepository sessions;
    @Mock private CourseModuleRepository modules;
    @Mock private ExaminationAttemptRepository attempts;
    @Mock private StudentRepository students;
    @Mock private UserRepository users;
    private ExaminationSpecialResultsService service;
    private ExaminationSession session;
    private ExaminationAttempt attempt;
    private Student student;
    private User junior;
    private User senior;

    @BeforeEach
    void setUp() {
        service = new ExaminationSpecialResultsService(sessions, modules, attempts, students, users);
        CourseModule module = new CourseModule();
        ReflectionTestUtils.setField(module, "moduleId", 10L);
        module.setModuleCode("COSC 12013");
        module.setModuleName("Computing");
        module.setSemester((short) 2);
        session = new ExaminationSession();
        ReflectionTestUtils.setField(session, "id", 50L);
        session.setModule(module);
        session.setSemester((short) 2);
        session.setExaminationAcademicYear("2024/2025");
        student = new Student();
        ReflectionTestUtils.setField(student, "id", 1L);
        student.setRegistrationNumber("BS/2021/078");
        student.setFullName("Bimal Student");
        StudentAnnualRegistration annual = new StudentAnnualRegistration();
        annual.setStudent(student);
        StudentModuleRegistration original = new StudentModuleRegistration();
        ReflectionTestUtils.setField(original, "id", 70L);
        original.setAnnualRegistration(annual);
        original.setModule(module);
        attempt = new ExaminationAttempt();
        attempt.setStudentModuleRegistration(original);
        attempt.setExaminationSession(session);
        attempt.setAttemptNumber((short) 1);
        attempt.setAttemptType(ExaminationAttempt.AttemptType.INITIAL);
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        junior = new User("junior", "hash", UserRole.JUNIOR_STAFF);
        junior.setActive(true);
        junior.setMustChangePassword(false);
        senior = new User("senior", "hash", UserRole.SENIOR_STAFF);
        senior.setActive(true);
        senior.setMustChangePassword(false);
        lenient().when(users.findByUsername("junior")).thenReturn(Optional.of(junior));
        lenient().when(users.findByUsername("senior")).thenReturn(Optional.of(senior));
        lenient().when(sessions.findModuleIdById(50L)).thenReturn(Optional.of(10L));
        lenient().when(modules.findByIdForUpdate(10L)).thenReturn(Optional.of(module));
        lenient().when(sessions.findByIdForUpdate(50L)).thenReturn(Optional.of(session));
        lenient().when(sessions.findById(50L)).thenReturn(Optional.of(session));
        lenient().when(students.findByRegistrationNumber("BS/2021/078"))
                .thenReturn(Optional.of(student));
        lenient().when(attempts.findBySessionForUpdate(50L)).thenReturn(List.of(attempt));
        lenient().when(attempts.findByExaminationSession_IdOrderByIdAsc(50L))
                .thenReturn(List.of(attempt));
        lenient().when(attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(70L))
                .thenReturn(List.of(attempt));
    }

    @Test
    void recordsBothFinalMedicalDecisionsAndLeavesOtherFieldsIntact() {
        var approved = service.recordMedical(50L, medical("APPROVED"), "junior");
        assertEquals("APPROVED", approved.medicalStatus());
        assertTrue(approved.changed());
        assertEquals(ExaminationAttempt.AttendanceStatus.ABSENT, attempt.getAttendanceStatus());
        assertNull(attempt.getMarks());
        assertEquals(ExaminationAttempt.PublicationStatus.UNPUBLISHED,
                attempt.getPublicationStatus());
        assertSame(junior, attempt.getUpdatedBy());
        var timestamp = attempt.getUpdatedAt();
        assertFalse(service.recordMedical(50L, medical("APPROVED"), "junior").changed());
        assertEquals(timestamp, attempt.getUpdatedAt());
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordMedical(50L,
                medical("REJECTED"), "junior")));
        verify(attempts, times(1)).saveAndFlush(attempt);

        attempt.setMedicalStatus(ExaminationAttempt.MedicalStatus.NOT_APPLIED);
        assertEquals("REJECTED", service.recordMedical(50L, medical("REJECTED"), "junior")
                .medicalStatus());
        assertFalse(service.recordMedical(50L, medical("REJECTED"), "junior").changed());
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordMedical(50L,
                medical("APPROVED"), "junior")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "NOT_APPLIED", "invalid", ""})
    void rejectsUnsupportedMedicalInputs(String value) {
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.recordMedical(50L, medical(value), "junior")));
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsMissingMedicalValueWrongAttendanceAndOrdinaryMarks() {
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.recordMedical(50L, medical(null), "junior")));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.PRESENT);
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.recordMedical(50L, medical("APPROVED"), "junior")));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.NOT_RECORDED);
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.recordMedical(50L, medical("APPROVED"), "junior")));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        attempt.setOfficialGrade("A");
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.recordMedical(50L, medical("APPROVED"), "junior")));
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsUnknownStudentAndMissingAttempt() {
        when(students.findByRegistrationNumber("BS/2021/078")).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND,
                status(() -> service.recordMedical(50L, medical("APPROVED"), "junior")));
        when(students.findByRegistrationNumber("BS/2021/078")).thenReturn(Optional.of(student));
        when(attempts.findBySessionForUpdate(50L)).thenReturn(List.of());
        assertEquals(HttpStatus.NOT_FOUND,
                status(() -> service.recordMedical(50L, medical("APPROVED"), "junior")));
    }

    @Test
    void rejectsMissingSessionBeforeChangingAnyAttempt() {
        when(sessions.findModuleIdById(50L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND,
                status(() -> service.recordMedical(50L, medical("APPROVED"), "junior")));
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void appliesAndResolvesWithheldWithoutChangingMarksOrMedicalStatus() {
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.PRESENT);
        attempt.setMarks(new BigDecimal("88.00"));
        attempt.setCalculatedGrade("A+");
        attempt.setOfficialGrade("A+");
        var applied = service.recordWithheld(50L, withheld("UNDER_INVESTIGATION"), "senior");
        assertTrue(applied.changed());
        assertEquals("UNDER_INVESTIGATION", applied.withheldStatus());
        assertFalse(service.recordWithheld(50L, withheld("UNDER_INVESTIGATION"), "senior").changed());
        assertEquals("CLEARED", service.recordWithheld(50L, withheld("CLEARED"), "senior")
                .withheldStatus());
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordWithheld(50L,
                withheld("PENALTY_CONFIRMED"), "senior")));
        assertEquals(new BigDecimal("88.00"), attempt.getMarks());
        assertEquals("A+", attempt.getCalculatedGrade());
        assertEquals("A+", attempt.getOfficialGrade());
        assertEquals(ExaminationAttempt.MedicalStatus.NOT_APPLIED, attempt.getMedicalStatus());
        assertEquals(ExaminationAttempt.PublicationStatus.UNPUBLISHED,
                attempt.getPublicationStatus());
        assertSame(senior, attempt.getUpdatedBy());
        verify(attempts, times(2)).saveAndFlush(attempt);
    }

    @Test
    void confirmsPenaltyAndBlocksInvalidWithheldTransitionsAndAttendance() {
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.PRESENT);
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.recordWithheld(50L, withheld("NONE"), "senior")));
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.recordWithheld(50L, withheld(null), "senior")));
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.recordWithheld(50L, withheld("CLEARED"), "senior")));
        service.recordWithheld(50L, withheld("UNDER_INVESTIGATION"), "senior");
        assertEquals("PENALTY_CONFIRMED", service.recordWithheld(50L,
                withheld("PENALTY_CONFIRMED"), "senior").withheldStatus());
        assertFalse(service.recordWithheld(50L, withheld("PENALTY_CONFIRMED"), "senior").changed());
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.recordWithheld(50L, withheld("CLEARED"), "senior")));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordWithheld(50L,
                withheld("PENALTY_CONFIRMED"), "senior")));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.NOT_RECORDED);
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordWithheld(50L,
                withheld("PENALTY_CONFIRMED"), "senior")));
    }

    @Test
    void protectsSubsequentMedicalAndWhRepeatAttempts() {
        ExaminationAttempt next = new ExaminationAttempt();
        next.setAttemptNumber((short) 2);
        next.setAttemptType(ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP);
        when(attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(70L))
                .thenReturn(List.of(attempt, next));
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.recordMedical(50L, medical("REJECTED"), "junior")));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.PRESENT);
        next.setAttemptType(ExaminationAttempt.AttemptType.WH_REPEAT);
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordWithheld(50L,
                withheld("UNDER_INVESTIGATION"), "senior")));
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsCrossRoleCallsAndReturnsStaffFacingCandidates() {
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.recordMedical(50L, medical("APPROVED"), "senior")));
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.recordWithheld(50L, withheld("UNDER_INVESTIGATION"), "junior")));
        assertEquals("BS/2021/078", service.getCandidates(50L, "junior").candidates()
                .getFirst().registrationNumber());
        assertEquals(1, service.getCandidates(50L, "senior").candidates().size());
        verify(attempts, never()).saveAndFlush(any());
    }

    private ExaminationMedicalDecisionRequest medical(String status) {
        return new ExaminationMedicalDecisionRequest("BS/2021/078", status);
    }

    private ExaminationWithheldDecisionRequest withheld(String status) {
        return new ExaminationWithheldDecisionRequest("BS/2021/078", status);
    }

    private HttpStatus status(Runnable action) {
        return (HttpStatus) assertThrows(ResponseStatusException.class, action::run).getStatusCode();
    }
}
