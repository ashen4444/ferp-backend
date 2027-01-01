package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationCandidatesResponse;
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
import com.ferp.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class ExaminationResultPublicationServiceTest {

    @Mock private ExaminationSessionRepository sessions;
    @Mock private CourseModuleRepository modules;
    @Mock private ExaminationAttemptRepository attempts;
    @Mock private ExaminationAttendanceService attendance;
    @Mock private ExaminationMarksImportService marksImport;
    @Mock private UserRepository users;
    private ExaminationResultPublicationService service;
    private ExaminationSession session;
    private ExaminationAttempt normal;
    private ExaminationAttempt withheld;
    private ExaminationAttempt absent;
    private User senior;
    private User junior;

    @BeforeEach
    void setUp() {
        service = new ExaminationResultPublicationService(sessions, modules, attempts, attendance,
                marksImport, new ExaminationGradeCalculator(), users);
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
        normal = attempt(1L, 71L, "BS/2021/001", ExaminationAttempt.AttendanceStatus.PRESENT);
        normal.setMarks(new BigDecimal("87.00"));
        normal.setCalculatedGrade("A+");
        normal.setOfficialGrade("A+");
        withheld = attempt(2L, 72L, "BS/2021/002", ExaminationAttempt.AttendanceStatus.PRESENT);
        withheld.setMarks(new BigDecimal("92.00"));
        withheld.setCalculatedGrade("A+");
        withheld.setOfficialGrade("A+");
        withheld.setWithheldStatus(ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION);
        absent = attempt(3L, 73L, "BS/2021/003", ExaminationAttempt.AttendanceStatus.ABSENT);
        absent.setMedicalStatus(ExaminationAttempt.MedicalStatus.APPROVED);
        senior = new User("senior", "hash", UserRole.SENIOR_STAFF);
        senior.setActive(true);
        senior.setMustChangePassword(false);
        junior = new User("junior", "hash", UserRole.JUNIOR_STAFF);
        junior.setActive(true);
        junior.setMustChangePassword(false);
        lenient().when(users.findByUsername("senior")).thenReturn(Optional.of(senior));
        lenient().when(users.findByUsername("junior")).thenReturn(Optional.of(junior));
        lenient().when(sessions.findById(50L)).thenReturn(Optional.of(session));
        lenient().when(sessions.findModuleIdById(50L)).thenReturn(Optional.of(10L));
        lenient().when(modules.findByIdForUpdate(10L)).thenReturn(Optional.of(module));
        lenient().when(sessions.findByIdForUpdate(50L)).thenReturn(Optional.of(session));
        lenient().when(attempts.findByExaminationSession_IdOrderByIdAsc(50L))
                .thenReturn(List.of(normal, withheld, absent));
        lenient().when(attempts.findBySessionForUpdate(50L))
                .thenReturn(List.of(normal, withheld, absent));
        lenient().when(attendance.getCandidates(50L))
                .thenReturn(new ExaminationCandidatesResponse(null, List.of(
                        candidate("BS/2021/001", ExaminationAttempt.AttendanceStatus.PRESENT),
                        candidate("BS/2021/002", ExaminationAttempt.AttendanceStatus.PRESENT),
                        candidate("BS/2021/003", ExaminationAttempt.AttendanceStatus.ABSENT))));
        lenient().when(marksImport.matchesCandidate(eq(session), any(), any())).thenReturn(true);
    }

    @Test
    void previewsCountsAndPublishesAllPresentIncludingWh() {
        var review = service.preview(50L, "junior");
        assertTrue(review.canPublish());
        assertEquals(3, review.totalCandidates());
        assertEquals(2, review.presentCandidates());
        assertEquals(1, review.absentCandidates());
        assertEquals(2, review.completeOrdinaryResults());
        assertEquals(1, review.activeWithheldCandidates());
        assertEquals(1, review.completeWithheldResults());
        assertEquals(1, review.medicalApprovedCandidates());
        when(attempts.publishIfUnpublished(anyLong(), eq(senior), any(), any(), any()))
                .thenReturn(1);
        var published = service.publish(50L, "senior");
        assertEquals(2, published.publishedCount());
        assertEquals(1, published.absentCount());
        assertEquals("senior", published.publishedBy());
        assertNotNull(published.publishedAt());
        verify(attempts).publishIfUnpublished(eq(1L), eq(senior), any(),
                eq(ExaminationAttempt.PublicationStatus.PUBLISHED),
                eq(ExaminationAttempt.PublicationStatus.UNPUBLISHED));
        verify(attempts).publishIfUnpublished(eq(2L), eq(senior), any(),
                eq(ExaminationAttempt.PublicationStatus.PUBLISHED),
                eq(ExaminationAttempt.PublicationStatus.UNPUBLISHED));
        verify(attempts, never()).publishIfUnpublished(eq(3L), any(), any(), any(), any());
    }

    @Test
    void rejectsMissingMarksGradesAndInvalidWhResultBeforeWriting() {
        withheld.setMarks(null);
        assertProblem("BS/2021/002", "marks");
        withheld.setMarks(new BigDecimal("92"));
        withheld.setCalculatedGrade(null);
        assertProblem("BS/2021/002", "calculated grade");
        withheld.setCalculatedGrade("A+");
        withheld.setOfficialGrade(null);
        assertProblem("BS/2021/002", "official grade");
        withheld.setOfficialGrade("A+");
        normal.setOfficialGrade("C");
        assertProblem("BS/2021/001", "do not match");
        verify(attempts, never()).publishIfUnpublished(anyLong(), any(), any(), any(), any());
    }

    @Test
    void rejectsRepeatGradesThatExceedCAndFractionalMarks() {
        withheld.setAttemptType(ExaminationAttempt.AttemptType.WH_REPEAT);
        assertProblem("BS/2021/002", "do not match");
        withheld.setOfficialGrade("C");
        assertTrue(service.preview(50L, "senior").canPublish());
        withheld.setMarks(new BigDecimal("92.50"));
        assertProblem("BS/2021/002", "Invalid numerical marks");
    }

    @Test
    void rejectsUncompletedAttendanceAndInvalidAbsence() {
        session.setAttendanceStatus(ExaminationSession.AttendanceStatus.NOT_COMPLETED);
        assertFalse(service.preview(50L, "senior").canPublish());
        assertEquals(HttpStatus.CONFLICT, status(() -> service.publish(50L, "senior")));
        session.setAttendanceStatus(ExaminationSession.AttendanceStatus.COMPLETED);
        absent.setMarks(new BigDecimal("42"));
        assertProblem("BS/2021/003", "ABSENT");
        absent.setMarks(null);
        absent.setMedicalStatus(ExaminationAttempt.MedicalStatus.REJECTED);
        assertEquals(1, service.preview(50L, "senior").medicalRejectedCandidates());
    }

    @Test
    void rejectsMissingAttemptAndInvalidCandidateRelationship() {
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of(normal, absent));
        var missing = service.preview(50L, "senior");
        assertFalse(missing.canPublish());
        assertTrue(missing.problems().stream().anyMatch(problem ->
                "BS/2021/002".equals(problem.registrationNumber())
                        && problem.message().contains("no examination attempt")));
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L))
                .thenReturn(List.of(normal, withheld, absent));
        when(marksImport.matchesCandidate(eq(session), any(), eq(withheld))).thenReturn(false);
        assertProblem("BS/2021/002", "does not match candidate");
    }

    @Test
    void rejectsAlreadyPublishedAndMixedStatesWithoutRewritingMetadata() {
        normal.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        normal.setPublishedBy(senior);
        Instant original = Instant.parse("2024-05-01T00:00:00Z");
        normal.setPublishedAt(original);
        assertEquals("MIXED", service.preview(50L, "senior").publicationState());
        assertEquals(HttpStatus.CONFLICT, status(() -> service.publish(50L, "senior")));
        withheld.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        withheld.setPublishedBy(senior);
        withheld.setPublishedAt(original);
        assertEquals("ALREADY_PUBLISHED", service.preview(50L, "senior").publicationState());
        assertEquals(HttpStatus.CONFLICT, status(() -> service.publish(50L, "senior")));
        assertEquals(original, normal.getPublishedAt());
        verify(attempts, never()).publishIfUnpublished(anyLong(), any(), any(), any(), any());
    }

    @Test
    void rejectsStaleConditionalUpdateAndInactiveStaff() {
        when(attempts.publishIfUnpublished(anyLong(), eq(senior), any(), any(), any()))
                .thenReturn(0);
        assertEquals(HttpStatus.CONFLICT, status(() -> service.publish(50L, "senior")));
        senior.setActive(false);
        assertEquals(HttpStatus.FORBIDDEN, status(() -> service.publish(50L, "senior")));
        senior.setActive(true);
        senior.setMustChangePassword(true);
        assertEquals(HttpStatus.FORBIDDEN, status(() -> service.preview(50L, "senior")));
        assertEquals(HttpStatus.FORBIDDEN, status(() -> service.publish(50L, "junior")));
    }

    @Test
    void reportsInvalidAndMissingSessionIds() {
        assertEquals(HttpStatus.BAD_REQUEST, status(() -> service.preview(0L, "junior")));
        assertEquals(HttpStatus.BAD_REQUEST, status(() -> service.publish(0L, "senior")));
        when(sessions.findById(50L)).thenReturn(Optional.empty());
        when(sessions.findModuleIdById(50L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, status(() -> service.preview(50L, "junior")));
        assertEquals(HttpStatus.NOT_FOUND, status(() -> service.publish(50L, "senior")));
    }

    private void assertProblem(String number, String fragment) {
        var review = service.preview(50L, "senior");
        assertFalse(review.canPublish());
        assertTrue(review.problems().stream().anyMatch(problem ->
                number.equals(problem.registrationNumber())
                        && problem.message().contains(fragment)));
        assertEquals(HttpStatus.CONFLICT, status(() -> service.publish(50L, "senior")));
    }

    private ExaminationAttempt attempt(Long id, Long originalId, String number,
                                       ExaminationAttempt.AttendanceStatus status) {
        Student student = new Student();
        student.setRegistrationNumber(number);
        student.setFullName("Student " + number);
        StudentAnnualRegistration annual = new StudentAnnualRegistration();
        annual.setStudent(student);
        annual.setAcademicYear("2024/2025");
        StudentModuleRegistration original = new StudentModuleRegistration();
        ReflectionTestUtils.setField(original, "id", originalId);
        original.setAnnualRegistration(annual);
        original.setModule(session.getModule());
        ExaminationAttempt attempt = new ExaminationAttempt();
        ReflectionTestUtils.setField(attempt, "id", id);
        attempt.setStudentModuleRegistration(original);
        attempt.setExaminationSession(session);
        attempt.setAttemptNumber((short) 1);
        attempt.setAttemptType(ExaminationAttempt.AttemptType.INITIAL);
        attempt.setAttendanceStatus(status);
        return attempt;
    }

    private ExaminationCandidatesResponse.Candidate candidate(String number,
                                                              ExaminationAttempt.AttendanceStatus status) {
        return new ExaminationCandidatesResponse.Candidate(number, "S. Student", "Student " + number,
                ExaminationCandidatesResponse.CandidateSource.INITIAL, status);
    }

    private HttpStatus status(Runnable action) {
        return (HttpStatus) assertThrows(ResponseStatusException.class, action::run).getStatusCode();
    }
}
