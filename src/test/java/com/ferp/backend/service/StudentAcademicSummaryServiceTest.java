package com.ferp.backend.service;

import com.ferp.backend.dto.StudentAcademicSummaryResponse;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.StudentModuleRegistrationRepository;
import com.ferp.backend.repository.StudentRepository;
import com.ferp.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentAcademicSummaryServiceTest {

    @Mock private UserRepository users;
    @Mock private StudentRepository students;
    @Mock private StudentModuleRegistrationRepository registrations;
    @Mock private ExaminationAttemptRepository attempts;
    private StudentAcademicSummaryService service;
    private User account;
    private Student student;
    private DegreeProgramme programme;

    @BeforeEach
    void setUp() {
        service = new StudentAcademicSummaryService(users, students, registrations,
                attempts, new StudentResultVisibility());
        account = new User("student-account", "hash", UserRole.STUDENT);
        ReflectionTestUtils.setField(account, "id", 7L);
        account.setActive(true);
        account.setMustChangePassword(false);
        programme = new DegreeProgramme();
        programme.setDurationYears((short) 3);
        student = new Student();
        ReflectionTestUtils.setField(student, "id", 10L);
        student.setDegreeProgramme(programme);
        student.setUserAccount(account);
        lenient().when(users.findByUsername("student-account")).thenReturn(Optional.of(account));
        lenient().when(students.findByUserAccount_Id(7L)).thenReturn(Optional.of(student));
        lenient().when(registrations.findParticipatingForStudent(10L,
                StudentModuleRegistration.RegistrationStatus.ACTIVE)).thenReturn(List.of());
    }

    @ParameterizedTest
    @CsvSource({"A+,3", "A,3", "A-,3", "B+,3", "B,3", "B-,3", "C+,3", "C,3",
            "C-,0", "D+,0", "D,0", "E,0"})
    void awardsCreditsOnlyForPublishedOfficialGradesAtLeastC(String grade, int expected) {
        CourseModule module = module(11L, 1, 1, 3);
        when(registrations.findParticipatingForStudent(10L,
                StudentModuleRegistration.RegistrationStatus.ACTIVE))
                .thenReturn(List.of(registration(module, true)));
        when(attempts.findForStudentResults(10L)).thenReturn(List.of(attempt(module, grade, true)));
        var totals = service.getOwnSummary("student-account", null, null).totals();
        assertEquals(3, totals.registeredCredits());
        assertEquals(expected, totals.earnedCredits());
        assertEquals(3 - expected, totals.remainingCredits());
        assertEquals(expected == 3 ? 1 : 0, totals.earnedModules());
    }

    @Test
    void deduplicatesRegistrationsAndAttemptsAndKeepsEarlierPassingCredit() {
        CourseModule first = module(11L, 1, 1, 3);
        CourseModule second = module(12L, 1, 2, 2);
        CourseModule third = module(13L, 2, 1, 3);
        when(registrations.findParticipatingForStudent(10L,
                StudentModuleRegistration.RegistrationStatus.ACTIVE)).thenReturn(List.of(
                registration(first, true), registration(first, true), registration(second, true),
                registration(third, true)));
        var initialFail = attempt(first, "E", true);
        var repeatPass = attempt(first, "C", true);
        repeatPass.setAttemptNumber((short) 2);
        repeatPass.setAttemptType(ExaminationAttempt.AttemptType.ORDINARY_REPEAT);
        var laterFail = attempt(first, "D", true);
        laterFail.setAttemptNumber((short) 3);
        var pending = attempt(first, "A+", false);
        pending.setAttemptNumber((short) 4);
        when(attempts.findForStudentResults(10L)).thenReturn(List.of(initialFail, repeatPass,
                laterFail, pending, attempt(second, "A", true), attempt(third, "C", false)));
        var result = service.getOwnSummary("student-account", null, null);
        assertEquals(8, result.totals().registeredCredits());
        assertEquals(5, result.totals().earnedCredits());
        assertEquals(3, result.totals().remainingCredits());
        assertEquals(3, result.totals().registeredModules());
        assertEquals(2, result.totals().earnedModules());
        assertEquals(3, result.years().getFirst().semesters().getFirst()
                .totals().earnedCredits());
        assertEquals(2, result.years().getFirst().semesters().getLast()
                .totals().earnedCredits());
        assertEquals(5, result.years().getFirst().totals().earnedCredits());
        assertEquals(0, result.years().get(1).totals().earnedCredits());
        assertEquals(result.years().getFirst().semesters().stream()
                        .mapToInt(item -> item.totals().registeredCredits()).sum(),
                result.years().getFirst().totals().registeredCredits());
        assertEquals(result.years().stream().mapToInt(item -> item.totals().earnedCredits()).sum(),
                result.totals().earnedCredits());
    }

    @Test
    void specialResultsAndUnpublishedAttemptsDoNotAwardHiddenCredits() {
        CourseModule module = module(11L, 1, 1, 3);
        when(registrations.findParticipatingForStudent(10L,
                StudentModuleRegistration.RegistrationStatus.ACTIVE))
                .thenReturn(List.of(registration(module, true)));
        ExaminationAttempt attempt = attempt(module, "A+", true);
        when(attempts.findForStudentResults(10L)).thenReturn(List.of(attempt));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        assertEquals(0, earned());
        attempt.setMedicalStatus(ExaminationAttempt.MedicalStatus.APPROVED);
        assertEquals(0, earned());
        attempt.setMedicalStatus(ExaminationAttempt.MedicalStatus.NOT_APPLIED);
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.PRESENT);
        attempt.setWithheldStatus(ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION);
        assertEquals(0, earned());
        attempt.setWithheldStatus(ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED);
        assertEquals(0, earned());
        attempt.setWithheldStatus(ExaminationAttempt.WithheldStatus.CLEARED);
        assertEquals(3, earned());
        attempt.setPublicationStatus(ExaminationAttempt.PublicationStatus.UNPUBLISHED);
        assertEquals(0, earned());
        attempt.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        attempt.setAttemptType(ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP);
        assertEquals(3, earned());
    }

    @Test
    void recomputesAfterCorrectionInBothDirectionsAndKeepsEarlierPass() {
        CourseModule module = module(11L, 1, 1, 3);
        when(registrations.findParticipatingForStudent(10L,
                StudentModuleRegistration.RegistrationStatus.ACTIVE))
                .thenReturn(List.of(registration(module, true)));
        ExaminationAttempt corrected = attempt(module, "C-", true);
        when(attempts.findForStudentResults(10L)).thenReturn(List.of(corrected));
        assertEquals(0, earned());
        corrected.setOfficialGrade("C");
        assertEquals(3, earned());
        corrected.setOfficialGrade("C-");
        assertEquals(0, earned());
        corrected.setPublicationStatus(ExaminationAttempt.PublicationStatus.UNPUBLISHED);
        corrected.setOfficialGrade("C");
        assertEquals(0, earned());
        ExaminationAttempt earlierPass = attempt(module, "A", true);
        when(attempts.findForStudentResults(10L)).thenReturn(List.of(earlierPass, corrected));
        assertEquals(3, earned());
        corrected.setWithheldStatus(ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION);
        assertEquals(3, earned());
        corrected.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        corrected.setMedicalStatus(ExaminationAttempt.MedicalStatus.APPROVED);
        assertEquals(3, earned());
    }

    @Test
    void excludesFourthYearFromOverallUntilEnabled() {
        CourseModule fourth = module(14L, 4, 2, 3);
        when(registrations.findParticipatingForStudent(10L,
                StudentModuleRegistration.RegistrationStatus.ACTIVE))
                .thenReturn(List.of(registration(fourth, true)));
        when(attempts.findForStudentResults(10L)).thenReturn(List.of(attempt(fourth, "A+", true)));
        assertEquals(0, service.getOwnSummary("student-account", null, null)
                .totals().registeredCredits());
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnSummary("student-account", 4, null)));
        student.setFourthYearDisplayEnabled(true);
        assertEquals(3, service.getOwnSummary("student-account", 4, 2)
                .totals().earnedCredits());
        student.setFourthYearDisplayEnabled(false);
        programme.setDurationYears((short) 4);
        assertEquals(3, service.getOwnSummary("student-account", null, null)
                .totals().registeredCredits());
    }

    @Test
    void returnsZeroSummaryAndValidatesFilters() {
        var empty = service.getOwnSummary("student-account", null, null);
        assertEquals(StudentAcademicSummaryResponse.Scope.OVERALL, empty.scope());
        assertEquals(0, empty.totals().registeredCredits());
        assertEquals(3, empty.years().size());
        assertEquals(StudentAcademicSummaryResponse.Scope.YEAR,
                service.getOwnSummary("student-account", 1, null).scope());
        assertEquals(StudentAcademicSummaryResponse.Scope.SEMESTER,
                service.getOwnSummary("student-account", 1, 2).scope());
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.getOwnSummary("student-account", 0, null)));
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.getOwnSummary("student-account", 1, 3)));
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.getOwnSummary("student-account", null, 1)));
    }

    @Test
    void rejectsUnlinkedInactiveAndStaffAccounts() {
        when(students.findByUserAccount_Id(7L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND,
                status(() -> service.getOwnSummary("student-account", null, null)));
        account.setActive(false);
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnSummary("student-account", null, null)));
        account.setActive(true);
        account.setMustChangePassword(true);
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnSummary("student-account", null, null)));
        account.setMustChangePassword(false);
        User staff = new User("student-account", "hash", UserRole.JUNIOR_STAFF);
        staff.setActive(true);
        when(users.findByUsername("student-account")).thenReturn(Optional.of(staff));
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnSummary("student-account", null, null)));
    }

    private int earned() {
        return service.getOwnSummary("student-account", null, null).totals().earnedCredits();
    }

    private CourseModule module(Long id, int year, int semester, int credit) {
        CourseModule module = new CourseModule();
        ReflectionTestUtils.setField(module, "moduleId", id);
        module.setYearOfStudy((short) year);
        module.setSemester((short) semester);
        module.setCreditValue((short) credit);
        return module;
    }

    private StudentModuleRegistration registration(CourseModule module, boolean active) {
        StudentModuleRegistration registration = new StudentModuleRegistration();
        registration.setModule(module);
        registration.setRegistrationStatus(active
                ? StudentModuleRegistration.RegistrationStatus.ACTIVE
                : StudentModuleRegistration.RegistrationStatus.DROPPED);
        return registration;
    }

    private ExaminationAttempt attempt(CourseModule module, String grade, boolean published) {
        ExaminationAttempt attempt = new ExaminationAttempt();
        attempt.setStudentModuleRegistration(registration(module, true));
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.PRESENT);
        attempt.setMedicalStatus(ExaminationAttempt.MedicalStatus.NOT_APPLIED);
        attempt.setOfficialGrade(grade);
        attempt.setAttemptNumber((short) 1);
        attempt.setAttemptType(ExaminationAttempt.AttemptType.INITIAL);
        attempt.setPublicationStatus(published
                ? ExaminationAttempt.PublicationStatus.PUBLISHED
                : ExaminationAttempt.PublicationStatus.UNPUBLISHED);
        return attempt;
    }

    private HttpStatus status(Runnable action) {
        return (HttpStatus) assertThrows(ResponseStatusException.class, action::run).getStatusCode();
    }
}
