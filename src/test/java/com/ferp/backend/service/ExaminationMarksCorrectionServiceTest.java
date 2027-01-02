package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationCandidatesResponse;
import com.ferp.backend.dto.ExaminationMarksCorrectionPreviewRequest;
import com.ferp.backend.dto.ExaminationMarksCorrectionRequest;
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
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExaminationMarksCorrectionServiceTest {

    @Mock private ExaminationSessionRepository sessions;
    @Mock private CourseModuleRepository modules;
    @Mock private ExaminationAttemptRepository attempts;
    @Mock private StudentRepository students;
    @Mock private UserRepository users;
    @Mock private ExaminationAttendanceService attendance;
    @Mock private ExaminationMarksImportService marksImport;
    private ExaminationMarksCorrectionService service;
    private ExaminationSession session;
    private ExaminationAttempt attempt;
    private User senior;
    private Student student;

    @BeforeEach
    void setUp() {
        service = new ExaminationMarksCorrectionService(sessions, modules, attempts, students,
                users, attendance, marksImport, new ExaminationGradeCalculator());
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
        session.setAttendanceStatus(ExaminationSession.AttendanceStatus.COMPLETED);
        student = new Student();
        ReflectionTestUtils.setField(student, "id", 1L);
        student.setRegistrationNumber("BS/2021/078");
        StudentAnnualRegistration annual = new StudentAnnualRegistration();
        annual.setStudent(student);
        StudentModuleRegistration original = new StudentModuleRegistration();
        ReflectionTestUtils.setField(original, "id", 70L);
        original.setAnnualRegistration(annual);
        original.setModule(module);
        attempt = new ExaminationAttempt();
        ReflectionTestUtils.setField(attempt, "id", 80L);
        attempt.setStudentModuleRegistration(original);
        attempt.setExaminationSession(session);
        attempt.setAttemptNumber((short) 1);
        attempt.setAttemptType(ExaminationAttempt.AttemptType.INITIAL);
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.PRESENT);
        attempt.setMarks(new BigDecimal("74.00"));
        attempt.setCalculatedGrade("A");
        attempt.setOfficialGrade("A");
        senior = new User("senior", "hash", UserRole.SENIOR_STAFF);
        senior.setActive(true);
        senior.setMustChangePassword(false);
        lenient().when(users.findByUsername("senior")).thenReturn(Optional.of(senior));
        lenient().when(sessions.findById(50L)).thenReturn(Optional.of(session));
        lenient().when(sessions.findModuleIdById(50L)).thenReturn(Optional.of(10L));
        lenient().when(modules.findByIdForUpdate(10L)).thenReturn(Optional.of(module));
        lenient().when(sessions.findByIdForUpdate(50L)).thenReturn(Optional.of(session));
        lenient().when(students.findByRegistrationNumber("BS/2021/078"))
                .thenReturn(Optional.of(student));
        lenient().when(attempts.findByExaminationSession_IdOrderByIdAsc(50L))
                .thenReturn(List.of(attempt));
        lenient().when(attempts.findBySessionForUpdate(50L)).thenReturn(List.of(attempt));
        lenient().when(attendance.getCandidates(50L)).thenReturn(new ExaminationCandidatesResponse(
                null, List.of(new ExaminationCandidatesResponse.Candidate("BS/2021/078",
                "B. Student", "Bimal Student", ExaminationCandidatesResponse.CandidateSource.INITIAL,
                ExaminationAttempt.AttendanceStatus.PRESENT))));
        lenient().when(marksImport.matchesCandidate(eq(session), any(), eq(attempt)))
                .thenReturn(true);
    }

    @Test
    void previewShowsOldAndProposedGradesWithoutChangingAttempt() {
        var preview = service.preview(50L, previewRequest("63"), "senior");
        assertEquals("COSC 12013", preview.moduleCode());
        assertEquals("Computing", preview.moduleName());
        assertEquals("2024/2025", preview.examinationAcademicYear());
        assertEquals((short) 1, preview.attemptNumber());
        assertEquals(new BigDecimal("74.00"), preview.previousMarks());
        assertEquals(new BigDecimal("63"), preview.proposedMarks());
        assertEquals("A", preview.previousOfficialGrade());
        assertEquals("B+", preview.proposedOfficialGrade());
        assertEquals(new BigDecimal("74.00"), attempt.getMarks());
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void correctsPublishedResultWithoutChangingPublicationOrWhMetadata() {
        attempt.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        attempt.setPublishedBy(senior);
        Instant originalPublication = Instant.parse("2024-05-01T00:00:00Z");
        attempt.setPublishedAt(originalPublication);
        attempt.setWithheldStatus(ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION);
        var response = service.correct(50L, correction("63", "74.00"), "senior");
        assertTrue(response.changed());
        assertEquals("A", response.previousOfficialGrade());
        assertEquals("B+", response.correctedOfficialGrade());
        assertEquals(new BigDecimal("63"), attempt.getMarks());
        assertEquals(ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION,
                attempt.getWithheldStatus());
        assertEquals(ExaminationAttempt.PublicationStatus.PUBLISHED,
                attempt.getPublicationStatus());
        assertSame(senior, attempt.getPublishedBy());
        assertEquals(originalPublication, attempt.getPublishedAt());
        assertSame(senior, attempt.getUpdatedBy());
        assertNotNull(attempt.getUpdatedAt());
        verify(attempts).saveAndFlush(attempt);
    }

    @Test
    void leavesUnpublishedResultPendingAndNoOpDoesNotTouchMetadata() {
        var originalTimestamp = attempt.getUpdatedAt();
        var unchanged = service.correct(50L, correction("74", "74.00"), "senior");
        assertFalse(unchanged.changed());
        assertEquals(originalTimestamp, attempt.getUpdatedAt());
        verify(attempts, never()).saveAndFlush(any());
        var corrected = service.correct(50L, correction("84", "74"), "senior");
        assertTrue(corrected.changed());
        assertEquals("A", corrected.correctedOfficialGrade());
        assertEquals(ExaminationAttempt.PublicationStatus.UNPUBLISHED,
                corrected.publicationStatus());
    }

    @Test
    void appliesRepeatCapsAndUncappedMedicalFollowUp() {
        attempt.setAttemptType(ExaminationAttempt.AttemptType.ORDINARY_REPEAT);
        attempt.setOfficialGrade("C");
        assertEquals("C", service.preview(50L, previewRequest("94"), "senior")
                .proposedOfficialGrade());
        attempt.setAttemptType(ExaminationAttempt.AttemptType.WH_REPEAT);
        assertEquals("C", service.correct(50L, correction("94", "74"), "senior")
                .correctedOfficialGrade());
        attempt.setAttemptType(ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP);
        attempt.setOfficialGrade("A+");
        assertEquals("A+", service.preview(50L, previewRequest("94"), "senior")
                .proposedOfficialGrade());
        attempt.setWithheldStatus(ExaminationAttempt.WithheldStatus.CLEARED);
        assertEquals("A+", service.correct(50L, correction("95", "94"), "senior")
                .correctedOfficialGrade());
        assertEquals(ExaminationAttempt.WithheldStatus.CLEARED, attempt.getWithheldStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "100.5", "101", "84.50"})
    void rejectsInvalidReplacementMarks(String marks) {
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.preview(50L, previewRequest(marks), "senior")));
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.correct(50L, correction(marks, "74"), "senior")));
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsMissingMarksAbsenceAndUnrecordedAttendance() {
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.correct(50L,
                        new ExaminationMarksCorrectionRequest("BS/2021/078", null,
                                new BigDecimal("74")), "senior")));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.correct(50L, correction("65", "74"), "senior")));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.NOT_RECORDED);
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.correct(50L, correction("65", "74"), "senior")));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.PRESENT);
        attempt.setMarks(null);
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.correct(50L, correction("65", "74"), "senior")));
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsStaleExpectedMarksAndDoesNotWrite() {
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.correct(50L, correction("65", "75"), "senior")));
        assertEquals(new BigDecimal("74.00"), attempt.getMarks());
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsExistingGradesThatDisagreeWithStoredMarks() {
        attempt.setOfficialGrade("C");
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.correct(50L, correction("63", "74"), "senior")));
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsMissingSessionStudentAttemptAndInvalidRelationship() {
        when(sessions.findById(50L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND,
                status(() -> service.preview(50L, previewRequest("64"), "senior")));
        when(sessions.findById(50L)).thenReturn(Optional.of(session));
        when(students.findByRegistrationNumber("BS/2021/078")).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND,
                status(() -> service.preview(50L, previewRequest("64"), "senior")));
        when(students.findByRegistrationNumber("BS/2021/078")).thenReturn(Optional.of(student));
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of());
        assertEquals(HttpStatus.NOT_FOUND,
                status(() -> service.preview(50L, previewRequest("64"), "senior")));
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of(attempt));
        when(marksImport.matchesCandidate(eq(session), any(), eq(attempt))).thenReturn(false);
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.preview(50L, previewRequest("64"), "senior")));
    }

    @Test
    void rejectsNonSeniorAndInactiveAccounts() {
        User junior = new User("junior", "hash", UserRole.JUNIOR_STAFF);
        junior.setActive(true);
        when(users.findByUsername("junior")).thenReturn(Optional.of(junior));
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.correct(50L, correction("63", "74"), "junior")));
        senior.setActive(false);
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.preview(50L, previewRequest("63"), "senior")));
        senior.setActive(true);
        senior.setMustChangePassword(true);
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.correct(50L, correction("63", "74"), "senior")));
    }

    private ExaminationMarksCorrectionPreviewRequest previewRequest(String marks) {
        return new ExaminationMarksCorrectionPreviewRequest("BS/2021/078", new BigDecimal(marks));
    }

    private ExaminationMarksCorrectionRequest correction(String marks, String old) {
        return new ExaminationMarksCorrectionRequest("BS/2021/078",
                new BigDecimal(marks), new BigDecimal(old));
    }

    private HttpStatus status(Runnable action) {
        return (HttpStatus) assertThrows(ResponseStatusException.class, action::run).getStatusCode();
    }
}
