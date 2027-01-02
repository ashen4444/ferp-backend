package com.ferp.backend.service;

import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentAnnualRegistration;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.StudentRepository;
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
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentExaminationResultsServiceTest {

    @Mock private UserRepository users;
    @Mock private StudentRepository students;
    @Mock private ExaminationAttemptRepository attempts;
    private StudentExaminationResultsService service;
    private User account;
    private Student student;
    private DegreeProgramme programme;

    @BeforeEach
    void setUp() {
        service = new StudentExaminationResultsService(users, students, attempts,
                new StudentResultVisibility());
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
        lenient().when(attempts.findForStudentResults(10L)).thenReturn(List.of());
    }

    @Test
    void groupsCompleteAttemptHistoryByOriginalModuleAndSortsDeterministically() {
        CourseModule module = module("COSC 12013", "Fundamentals of Computing", 1, 2);
        ExaminationAttempt first = attempt(module, 1, ExaminationAttempt.AttemptType.INITIAL,
                "2021/2022", ExaminationAttempt.AttendanceStatus.PRESENT);
        first.setOfficialGrade("E");
        first.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        ExaminationAttempt second = attempt(module, 2, ExaminationAttempt.AttemptType.ORDINARY_REPEAT,
                "2022/2023", ExaminationAttempt.AttendanceStatus.PRESENT);
        second.setOfficialGrade("C");
        second.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        ExaminationAttempt third = attempt(module, 3, ExaminationAttempt.AttemptType.ORDINARY_REPEAT,
                "2023/2024", ExaminationAttempt.AttendanceStatus.PRESENT);
        third.setOfficialGrade("C");
        third.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        CourseModule earlier = module("CHEM 12012", "Basic Chemistry", 1, 2);
        ExaminationAttempt chemistry = attempt(earlier, 1, ExaminationAttempt.AttemptType.INITIAL,
                "2021/2022", ExaminationAttempt.AttendanceStatus.PRESENT);
        chemistry.setOfficialGrade("A");
        chemistry.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        when(attempts.findForStudentResults(10L))
                .thenReturn(List.of(third, second, first, chemistry));
        var response = service.getOwnResults("student-account", 1, 2);
        var rows = response.years().getFirst().semesters().getFirst().results();
        assertEquals(List.of("CHEM 12012", "COSC 12013", "COSC 12013", "COSC 12013"),
                rows.stream().map(row -> row.moduleCode()).toList());
        assertEquals(List.of((short) 1, (short) 1, (short) 2, (short) 3),
                rows.stream().map(row -> row.attempt()).toList());
        assertEquals(List.of("2021/2022", "2022/2023", "2023/2024"),
                rows.stream().filter(row -> row.moduleCode().equals("COSC 12013"))
                        .map(row -> row.examinationAcademicYear()).toList());
        assertEquals(List.of("Initial", "Ordinary Repeat", "Ordinary Repeat"),
                rows.stream().filter(row -> row.moduleCode().equals("COSC 12013"))
                        .map(row -> row.attemptType()).toList());
        assertEquals("Fundamentals of Computing", rows.get(1).courseModuleName());
        assertEquals("C", rows.getLast().result());
        verify(students).findByUserAccount_Id(7L);
        verify(attempts).findForStudentResults(10L);
    }

    @Test
    void appliesMedicalAbsentWithheldAndPendingPriorityWithoutExposingGrades() {
        CourseModule module = module("MATH 12013", "Mathematics I", 1, 1);
        ExaminationAttempt item = attempt(module, 1, ExaminationAttempt.AttemptType.INITIAL,
                "2021/2022", ExaminationAttempt.AttendanceStatus.PRESENT);
        item.setOfficialGrade("A+");
        item.setCalculatedGrade("A+");
        item.setMarks(new BigDecimal("92"));
        when(attempts.findForStudentResults(10L)).thenReturn(List.of(item));
        assertDisplay("Pending", "");
        item.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        assertDisplay("A+", "");
        item.setWithheldStatus(ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION);
        assertDisplay("WH", "With-held");
        item.setWithheldStatus(ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED);
        assertDisplay("WH", "With-held");
        item.setWithheldStatus(ExaminationAttempt.WithheldStatus.CLEARED);
        assertDisplay("A+", "With held cleared");
        item.setPublicationStatus(ExaminationAttempt.PublicationStatus.UNPUBLISHED);
        assertDisplay("Pending", "With held cleared");
        item.setWithheldStatus(ExaminationAttempt.WithheldStatus.NONE);
        item.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        item.setMedicalStatus(ExaminationAttempt.MedicalStatus.APPROVED);
        assertDisplay("MED", "Medical approved");
        item.setMedicalStatus(ExaminationAttempt.MedicalStatus.REJECTED);
        assertDisplay("AB", "Medical rejected");
        item.setMedicalStatus(ExaminationAttempt.MedicalStatus.NOT_APPLIED);
        assertDisplay("AB", "Absent");
        item.setWithheldStatus(ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION);
        assertDisplay("WH", "With-held");
    }

    @Test
    void labelsMedicalAndWhFollowUpsIndependentlyOfAttemptNumber() {
        CourseModule module = module("ELEC 12012", "Basic Electronics", 1, 1);
        var medical = attempt(module, 2, ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP,
                "2022/2023", ExaminationAttempt.AttendanceStatus.PRESENT);
        var wh = attempt(module, 3, ExaminationAttempt.AttemptType.WH_REPEAT,
                "2023/2024", ExaminationAttempt.AttendanceStatus.PRESENT);
        when(attempts.findForStudentResults(10L)).thenReturn(List.of(wh, medical));
        var rows = service.getOwnResults("student-account", 1, 1).years().getFirst()
                .semesters().getFirst().results();
        assertEquals(List.of("Medical Follow-up", "WH Repeat"),
                rows.stream().map(row -> row.attemptType()).toList());
        assertEquals(List.of((short) 2, (short) 3),
                rows.stream().map(row -> row.attempt()).toList());
    }

    @Test
    void enforcesFourthYearAccessThroughDegreeAndIndividualFlag() {
        CourseModule fourth = module("COSC 42013", "Advanced Computing", 4, 2);
        var result = attempt(fourth, 1, ExaminationAttempt.AttemptType.INITIAL,
                "2024/2025", ExaminationAttempt.AttendanceStatus.PRESENT);
        when(attempts.findForStudentResults(10L)).thenReturn(List.of(result));
        var normal = service.getOwnResults("student-account", null, null);
        assertEquals(List.of(1, 2, 3), normal.availableYears());
        assertEquals(0, normal.years().stream().flatMap(year -> year.semesters().stream())
                .mapToInt(semester -> semester.results().size()).sum());
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnResults("student-account", 4, null)));
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnResults("student-account", 4, 2)));
        student.setFourthYearDisplayEnabled(true);
        assertEquals(1, service.getOwnResults("student-account", 4, 2).years()
                .getFirst().semesters().getFirst().results().size());
        student.setFourthYearDisplayEnabled(false);
        programme.setDurationYears((short) 4);
        assertEquals(List.of(1, 2, 3, 4), service.getOwnResults("student-account", null, null)
                .availableYears());
        assertSame(programme, student.getDegreeProgramme());
    }

    @Test
    void handlesNoAttemptsAndRejectsInvalidFilters() {
        var empty = service.getOwnResults("student-account", null, null);
        assertEquals(3, empty.years().size());
        assertTrue(empty.years().stream().flatMap(year -> year.semesters().stream())
                .allMatch(semester -> semester.results().isEmpty()));
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.getOwnResults("student-account", 0, null)));
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.getOwnResults("student-account", 1, 3)));
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.getOwnResults("student-account", null, 1)));
    }

    @Test
    void rejectsUnlinkedInactivePasswordChangeAndStaffAccounts() {
        when(students.findByUserAccount_Id(7L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND,
                status(() -> service.getOwnResults("student-account", null, null)));
        account.setActive(false);
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnResults("student-account", null, null)));
        account.setActive(true);
        account.setMustChangePassword(true);
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnResults("student-account", null, null)));
        account.setMustChangePassword(false);
        User staff = new User("student-account", "hash", UserRole.JUNIOR_STAFF);
        staff.setActive(true);
        when(users.findByUsername("student-account")).thenReturn(Optional.of(staff));
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnResults("student-account", null, null)));
        verify(attempts, never()).findForStudentResults(anyLong());
    }

    private void assertDisplay(String result, String status) {
        var row = service.getOwnResults("student-account", 1, 1).years().getFirst()
                .semesters().getFirst().results().getFirst();
        assertEquals(result, row.result());
        assertEquals(status, row.status());
        assertEquals("Mathematics I", row.courseModuleName());
    }

    private CourseModule module(String code, String name, int year, int semester) {
        CourseModule module = new CourseModule();
        module.setModuleCode(code);
        module.setModuleName(name);
        module.setYearOfStudy((short) year);
        module.setSemester((short) semester);
        return module;
    }

    private ExaminationAttempt attempt(CourseModule module, int number,
            ExaminationAttempt.AttemptType type, String year,
            ExaminationAttempt.AttendanceStatus attendance) {
        StudentAnnualRegistration annual = new StudentAnnualRegistration();
        annual.setStudent(student);
        StudentModuleRegistration original = new StudentModuleRegistration();
        original.setAnnualRegistration(annual);
        original.setModule(module);
        ExaminationSession session = new ExaminationSession();
        session.setExaminationAcademicYear(year);
        ExaminationAttempt attempt = new ExaminationAttempt();
        attempt.setStudentModuleRegistration(original);
        attempt.setExaminationSession(session);
        attempt.setAttemptNumber((short) number);
        attempt.setAttemptType(type);
        attempt.setAttendanceStatus(attendance);
        return attempt;
    }

    private HttpStatus status(Runnable action) {
        return (HttpStatus) assertThrows(ResponseStatusException.class, action::run).getStatusCode();
    }
}
