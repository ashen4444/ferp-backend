package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationCandidatesResponse;
import com.ferp.backend.dto.ExaminationMarksRowsRequest;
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
import com.ferp.backend.repository.StudentRepository;
import com.ferp.backend.repository.UserRepository;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExaminationMarksImportServiceTest {

    private final ExaminationMarksExcelParser parser = new ExaminationMarksExcelParser();
    private final ExaminationGradeCalculator grades = new ExaminationGradeCalculator();
    @Mock private ExaminationAttendanceService attendance;
    @Mock private ExaminationSessionRepository sessions;
    @Mock private CourseModuleRepository modules;
    @Mock private ExaminationAttemptRepository attempts;
    @Mock private StudentRepository students;
    @Mock private UserRepository users;
    private ExaminationMarksImportService service;
    private ExaminationSession session;
    private ExaminationAttempt attempt;
    private User staff;

    @BeforeEach
    void setUp() {
        service = new ExaminationMarksImportService(parser, grades, attendance, sessions,
                modules, attempts, students, users);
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
        Student student = new Student();
        student.setRegistrationNumber("BS/2021/078");
        student.setFullName("Bimal Student");
        StudentAnnualRegistration annual = new StudentAnnualRegistration();
        annual.setStudent(student);
        annual.setAcademicYear("2024/2025");
        StudentModuleRegistration original = new StudentModuleRegistration();
        ReflectionTestUtils.setField(original, "id", 70L);
        original.setAnnualRegistration(annual);
        original.setModule(module);
        attempt = new ExaminationAttempt();
        attempt.setStudentModuleRegistration(original);
        attempt.setExaminationSession(session);
        attempt.setAttemptNumber((short) 1);
        attempt.setAttemptType(ExaminationAttempt.AttemptType.INITIAL);
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.PRESENT);
        staff = new User("junior", "hash", UserRole.JUNIOR_STAFF);
        staff.setActive(true);
        staff.setMustChangePassword(false);
    }

    private static Stream<Arguments> gradeBoundaries() {
        return Stream.of(
                Arguments.of("0", "E"), Arguments.of("24", "E"),
                Arguments.of("25", "D"), Arguments.of("29", "D"),
                Arguments.of("30", "D+"), Arguments.of("34", "D+"),
                Arguments.of("35", "C-"), Arguments.of("39", "C-"),
                Arguments.of("40", "C"), Arguments.of("44", "C"),
                Arguments.of("45", "C+"), Arguments.of("49", "C+"),
                Arguments.of("50", "B-"), Arguments.of("54", "B-"),
                Arguments.of("55", "B"), Arguments.of("59", "B"),
                Arguments.of("60", "B+"), Arguments.of("64", "B+"),
                Arguments.of("65", "A-"), Arguments.of("69", "A-"),
                Arguments.of("70", "A"), Arguments.of("84", "A"),
                Arguments.of("85", "A+"), Arguments.of("100", "A+")
        );
    }

    @ParameterizedTest
    @MethodSource("gradeBoundaries")
    void calculatesEveryGradeBoundary(String marks, String expected) {
        var result = grades.calculate(new BigDecimal(marks), ExaminationAttempt.AttemptType.INITIAL);
        assertEquals(expected, result.calculatedGrade());
        assertEquals(expected, result.officialGrade());
    }

    @Test
    void capsOrdinaryAndWithheldRepeatsButNotMedicalFollowUp() {
        assertEquals("C", grades.calculate(new BigDecimal("94"),
                ExaminationAttempt.AttemptType.ORDINARY_REPEAT).officialGrade());
        assertEquals("A+", grades.calculate(new BigDecimal("94"),
                ExaminationAttempt.AttemptType.ORDINARY_REPEAT).calculatedGrade());
        assertEquals("D+", grades.calculate(new BigDecimal("32"),
                ExaminationAttempt.AttemptType.ORDINARY_REPEAT).officialGrade());
        assertEquals("C", grades.calculate(new BigDecimal("78"),
                ExaminationAttempt.AttemptType.WH_REPEAT).officialGrade());
        assertEquals("A+", grades.calculate(new BigDecimal("94"),
                ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP).officialGrade());
        assertEquals("A", grades.calculate(new BigDecimal("84.00"),
                ExaminationAttempt.AttemptType.INITIAL).officialGrade());
        for (String invalid : new String[]{"-1", "100.01", "84.50"}) {
            assertThrows(IllegalArgumentException.class, () -> grades.calculate(
                    new BigDecimal(invalid), ExaminationAttempt.AttemptType.INITIAL));
        }
    }

    @Test
    void templateHasExactlyTheRequiredHeaders() throws Exception {
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(parser.template()))) {
            assertEquals(1, workbook.getNumberOfSheets());
            var row = workbook.getSheetAt(0).getRow(0);
            assertEquals(2, row.getLastCellNum());
            assertEquals("registration_number", row.getCell(0).getStringCellValue());
            assertEquals("marks", row.getCell(1).getStringCellValue());
        }
    }

    @Test
    void parsesXlsxAndRejectsUnsupportedOrUnsafeFiles() throws Exception {
        byte[] valid = workbook("registration_number", "marks", "BS/2021/078", "84.00", false);
        var parsed = parser.parse(new MockMultipartFile("file", "marks.xlsx", null, valid));
        assertEquals(1, parsed.size());
        assertEquals(2, parsed.getFirst().rowNumber());
        assertEquals("BS/2021/078", parsed.getFirst().registrationNumber());
        assertEquals("84.00", parsed.getFirst().marks());
        for (String filename : new String[]{"marks.csv", "marks.xls", "marks.xlsm"}) {
            assertThrows(IllegalArgumentException.class, () -> parser.parse(
                    new MockMultipartFile("file", filename, null, valid)));
        }
        assertThrows(IllegalArgumentException.class, () -> parser.parse(
                new MockMultipartFile("file", "marks.xlsx", null, "not an Excel file".getBytes())));
        assertThrows(IllegalArgumentException.class, () -> parser.parse(
                new MockMultipartFile("file", "marks.xlsx", null,
                        workbook("marks", "registration_number", "BS/2021/078", "84", false))));
        var formula = parser.parse(new MockMultipartFile("file", "marks.xlsx", null,
                workbook("registration_number", "marks", "BS/2021/078", "1+2", true)));
        assertTrue(formula.getFirst().errors().contains("Formula cells are not allowed"));
    }

    @Test
    void previewValidatesMarksAndDoesNotPersist() {
        context();
        var valid = service.validateEdited(50L, new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, "BS/2021/078", "94"))), "junior");
        assertTrue(valid.canSave());
        assertEquals("A+", valid.rows().getFirst().calculatedGrade());
        assertEquals("A+", valid.rows().getFirst().officialGrade());
        for (String invalid : new String[]{"-1", "101", "84.50", "not-a-number"}) {
            var preview = service.validateEdited(50L, new ExaminationMarksRowsRequest(List.of(
                    new ExaminationMarksRowsRequest.Row(2, "BS/2021/078", invalid))), "junior");
            assertFalse(preview.canSave());
            assertFalse(preview.rows().getFirst().errors().isEmpty());
        }
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void rejectsAbsentCandidateAndDuplicateRows() {
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        context();
        var absent = service.validateEdited(50L, new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, "BS/2021/078", "80"))), "junior");
        assertFalse(absent.canSave());
        assertTrue(absent.rows().getFirst().errors().stream().anyMatch(error -> error.contains("Absent")));
        var duplicate = service.validateEdited(50L, new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, "BS/2021/078", "80"),
                new ExaminationMarksRowsRequest.Row(3, "BS/2021/078", "81"))), "junior");
        assertFalse(duplicate.canSave());
        assertTrue(duplicate.rows().getLast().errors().contains("Duplicate student registration number"));
    }

    @Test
    void rejectsUnknownStudentMissingAttemptAndConflictingPublishedResult() {
        context();
        var unknown = service.validateEdited(50L, new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, "BS/2021/099", "70"))), "junior");
        assertFalse(unknown.canSave());
        assertTrue(unknown.rows().getFirst().errors().stream()
                .anyMatch(error -> error.contains("does not exist")));
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of());
        var missing = service.validateEdited(50L, new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, "BS/2021/078", "70"))), "junior");
        assertTrue(missing.rows().getFirst().errors().contains("Matching examination attempt is missing"));
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of(attempt));
        attempt.setPublicationStatus(ExaminationAttempt.PublicationStatus.PUBLISHED);
        var published = service.validateEdited(50L, new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, "BS/2021/078", "70"))), "junior");
        assertFalse(published.canSave());
        assertTrue(published.rows().getFirst().errors().stream()
                .anyMatch(error -> error.contains("Published")));
    }

    @Test
    void rejectsUncompletedAttendanceAndMedicalApprovedAbsence() {
        context();
        session.setAttendanceStatus(ExaminationSession.AttendanceStatus.NOT_COMPLETED);
        var request = new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, "BS/2021/078", "70")));
        var conflict = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.validateEdited(50L, request, "junior"));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
        session.setAttendanceStatus(ExaminationSession.AttendanceStatus.COMPLETED);
        attempt.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        attempt.setMedicalStatus(ExaminationAttempt.MedicalStatus.APPROVED);
        assertFalse(service.validateEdited(50L, request, "junior").canSave());
        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void validatesMedicalFollowUpHistoryAndRejectsCancelledRegistration() {
        when(users.findByUsername("junior")).thenReturn(Optional.of(staff));
        when(sessions.findById(50L)).thenReturn(Optional.of(session));
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of(attempt));
        ExaminationSession previousSession = new ExaminationSession();
        ReflectionTestUtils.setField(previousSession, "id", 49L);
        previousSession.setModule(session.getModule());
        previousSession.setExaminationAcademicYear("2023/2024");
        attempt.getStudentModuleRegistration().getAnnualRegistration()
                .setAcademicYear("2023/2024");
        ExaminationAttempt previous = new ExaminationAttempt();
        previous.setStudentModuleRegistration(attempt.getStudentModuleRegistration());
        previous.setExaminationSession(previousSession);
        previous.setAttemptNumber((short) 1);
        previous.setAttemptType(ExaminationAttempt.AttemptType.INITIAL);
        previous.setAttendanceStatus(ExaminationAttempt.AttendanceStatus.ABSENT);
        previous.setMedicalStatus(ExaminationAttempt.MedicalStatus.APPROVED);
        RepeatMedicalRegistration registration = new RepeatMedicalRegistration();
        registration.setExaminationSession(session);
        registration.setStudentModuleRegistration(attempt.getStudentModuleRegistration());
        registration.setRegistrationType(RepeatMedicalRegistration.RegistrationType.MEDICAL);
        registration.setRegistrationStatus(RepeatMedicalRegistration.RegistrationStatus.REGISTERED);
        attempt.setRepeatMedicalRegistration(registration);
        attempt.setAttemptNumber((short) 2);
        attempt.setAttemptType(ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP);
        when(attendance.getCandidates(50L)).thenReturn(new ExaminationCandidatesResponse(null,
                List.of(new ExaminationCandidatesResponse.Candidate("BS/2021/078", "B. Student",
                        "Bimal Student", ExaminationCandidatesResponse.CandidateSource.MEDICAL,
                        ExaminationAttempt.AttendanceStatus.PRESENT))));
        when(attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(70L))
                .thenReturn(List.of(previous, attempt));
        var request = new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, "BS/2021/078", "94")));
        var valid = service.validateEdited(50L, request, "junior");
        assertTrue(valid.canSave());
        assertEquals("A+", valid.rows().getFirst().officialGrade());
        registration.setRegistrationStatus(RepeatMedicalRegistration.RegistrationStatus.CANCELLED);
        assertFalse(service.validateEdited(50L, request, "junior").canSave());
    }

    private void context() {
        when(users.findByUsername("junior")).thenReturn(Optional.of(staff));
        when(sessions.findById(50L)).thenReturn(Optional.of(session));
        when(attempts.findByExaminationSession_IdOrderByIdAsc(50L)).thenReturn(List.of(attempt));
        org.mockito.Mockito.lenient().when(attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(70L))
                .thenReturn(List.of(attempt));
        when(attendance.getCandidates(50L)).thenAnswer(invocation -> new ExaminationCandidatesResponse(
                null, List.of(new ExaminationCandidatesResponse.Candidate("BS/2021/078", "B. Student",
                "Bimal Student", ExaminationCandidatesResponse.CandidateSource.INITIAL,
                attempt.getAttendanceStatus()))));
    }

    private byte[] workbook(String firstHeader, String secondHeader, String number, String marks,
            boolean formula) throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Marks");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue(firstHeader);
            header.createCell(1).setCellValue(secondHeader);
            var data = sheet.createRow(1);
            data.createCell(0).setCellValue(number);
            if (formula) data.createCell(1, CellType.FORMULA).setCellFormula(marks);
            else data.createCell(1).setCellValue(marks);
            workbook.write(output);
            return output.toByteArray();
        }
    }
}
