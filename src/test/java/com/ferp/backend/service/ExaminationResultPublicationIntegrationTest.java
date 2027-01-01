package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationMarksRowsRequest;
import com.ferp.backend.dto.ExaminationWithheldDecisionRequest;
import com.ferp.backend.exception.ExaminationMarksValidationException;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import org.springframework.http.HttpStatus;
import java.time.Duration;

@SpringBootTest
@ActiveProfiles("test")
class ExaminationResultPublicationIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ExaminationResultPublicationService publication;
    @Autowired private ExaminationMarksImportService importService;
    @Autowired private ExaminationSpecialResultsService specialResults;

    private long juniorId;
    private long seniorId;
    private long programmeId;
    private long moduleId;
    private long sessionId;
    private final long[] originals = new long[4];
    private final long[] attemptIds = new long[4];
    private final String[] numbers = new String[4];
    private String juniorName;
    private String seniorName;

    @BeforeEach
    void setUp() throws SQLException {
        assertTestDatabase();
        String token;
        String code;
        String prefix;
        int phoneBase;
        do {
            token = UUID.randomUUID().toString().replace("-", "");
            StringBuilder letters = new StringBuilder(4);
            for (int i = 0; i < 4; i++) letters.append((char) ('A' + Character.digit(token.charAt(i), 16)));
            code = letters.toString();
            prefix = code.substring(0, 2);
            phoneBase = Math.abs(token.hashCode() % 99999990);
        } while (jdbc.queryForObject("SELECT COUNT(*) FROM degree_programmes WHERE programme_code = ? OR registration_prefix = ?",
                Long.class, code, prefix) != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM course_modules WHERE module_code = ?",
                Long.class, code + " 12012") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE registration_number LIKE ?",
                Long.class, prefix + "/2021/%") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE phone_number BETWEEN ? AND ?",
                Long.class, "07" + String.format("%08d", phoneBase),
                "07" + String.format("%08d", phoneBase + 3)) != 0);
        juniorName = "publication-junior-" + token;
        seniorName = "publication-senior-" + token;
        juniorId = user(juniorName, "JUNIOR_STAFF");
        seniorId = user(seniorName, "SENIOR_STAFF");
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Publication test programme', 4, ?) RETURNING id
                """, Long.class, code, prefix);
        moduleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Publication test module', 1, 2, 2) RETURNING module_id
                """, Long.class, code + " 12012");
        for (int i = 0; i < 4; i++) {
            numbers[i] = prefix + "/2021/" + String.format("%03d", i + 1);
            long studentId = jdbc.queryForObject("""
                    INSERT INTO students(registration_number, name_with_initials, full_name,
                        university_email, phone_number, degree_programme_id, intake_academic_year)
                    VALUES (?, 'P. Candidate', 'Publication Candidate', ?, ?, ?, '2021/2022') RETURNING id
                    """, Long.class, numbers[i], token + i + "@stu.kln.ac.lk",
                    "07" + String.format("%08d", phoneBase + i), programmeId);
            long annualId = jdbc.queryForObject("""
                    INSERT INTO student_annual_registrations(student_id, academic_year, academic_level, created_by)
                    VALUES (?, '2024/2025', 1, ?) RETURNING id
                    """, Long.class, studentId, juniorId);
            originals[i] = jdbc.queryForObject("""
                    INSERT INTO student_module_registrations(annual_registration_id, module_id,
                        registration_category, registration_status, created_by)
                    VALUES (?, ?, 'COMPULSORY', 'ACTIVE', ?) RETURNING id
                    """, Long.class, annualId, moduleId, juniorId);
        }
        sessionId = jdbc.queryForObject("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester,
                    attendance_status, attendance_completed_by, attendance_completed_at, created_by)
                VALUES (?, '2024/2025', 2, 'COMPLETED', ?, CURRENT_TIMESTAMP, ?) RETURNING id
                """, Long.class, moduleId, juniorId, juniorId);
        for (int i = 0; i < 4; i++) {
            attemptIds[i] = jdbc.queryForObject("""
                    INSERT INTO examination_attempts(student_module_registration_id,
                        examination_session_id, attempt_number, attempt_type, attendance_status,
                        medical_status, withheld_status, marks, calculated_grade, official_grade, created_by)
                    VALUES (?, ?, 1, 'INITIAL', ?, ?, ?, ?, ?, ?, ?) RETURNING id
                    """, Long.class, originals[i], sessionId, i < 2 ? "PRESENT" : "ABSENT",
                    i == 2 ? "APPROVED" : i == 3 ? "REJECTED" : "NOT_APPLIED",
                    i == 1 ? "UNDER_INVESTIGATION" : "NONE",
                    i == 0 ? new BigDecimal("87.00") : i == 1 ? new BigDecimal("92.00") : null,
                    i < 2 ? "A+" : null, i < 2 ? "A+" : null, juniorId);
        }
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (juniorId == 0) return;
        assertTestDatabase();
        jdbc.update("DELETE FROM examination_attempts WHERE examination_session_id IN (SELECT id FROM examination_sessions WHERE module_id = ?)", moduleId);
        jdbc.update("DELETE FROM repeat_medical_registrations WHERE examination_session_id IN (SELECT id FROM examination_sessions WHERE module_id = ?)", moduleId);
        jdbc.update("DELETE FROM examination_sessions WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM student_module_registrations WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM student_annual_registrations WHERE student_id IN (SELECT id FROM students WHERE degree_programme_id = ?)", programmeId);
        jdbc.update("DELETE FROM students WHERE degree_programme_id = ?", programmeId);
        jdbc.update("DELETE FROM course_modules WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM degree_programmes WHERE id = ?", programmeId);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", juniorId, seniorId);
    }

    @Test
    void publishesBothPresentResultsIncludingWhAndPreservesAbsencesAndMetadata() {
        var review = publication.preview(sessionId, juniorName);
        assertTrue(review.canPublish());
        assertEquals(4, review.totalCandidates());
        assertEquals(2, review.presentCandidates());
        assertEquals(2, review.absentCandidates());
        assertEquals(1, review.activeWithheldCandidates());
        assertEquals(1, review.completeWithheldResults());
        assertEquals(1, review.medicalApprovedCandidates());
        assertEquals(1, review.medicalRejectedCandidates());
        Timestamp previousUpdate = jdbc.queryForObject(
                "SELECT updated_at FROM examination_attempts WHERE id = ?", Timestamp.class, attemptIds[1]);
        var confirmation = publication.publish(sessionId, seniorName);
        assertEquals(2, confirmation.publishedCount());
        assertEquals(2, confirmation.absentCount());
        assertEquals(seniorName, confirmation.publishedBy());
        assertNotNull(confirmation.publishedAt());
        assertEquals(2, countPublished());
        assertEquals(List.of("92.00", "A+", "A+", "UNDER_INVESTIGATION", "PUBLISHED"),
                jdbc.queryForObject("""
                    SELECT marks, calculated_grade, official_grade, withheld_status, publication_status
                    FROM examination_attempts WHERE id = ?
                    """, (rs, row) -> List.of(rs.getBigDecimal(1).toPlainString(), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getString(5)), attemptIds[1]));
        assertEquals(previousUpdate, jdbc.queryForObject(
                "SELECT updated_at FROM examination_attempts WHERE id = ?", Timestamp.class, attemptIds[1]));
        assertEquals(2, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?
                    AND publication_status = 'PUBLISHED' AND published_by = ? AND published_at IS NOT NULL
                """, Integer.class, sessionId, seniorId));
        assertEquals(2, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?
                    AND attendance_status = 'ABSENT' AND publication_status = 'UNPUBLISHED'
                    AND marks IS NULL AND calculated_grade IS NULL AND official_grade IS NULL
                    AND published_by IS NULL AND published_at IS NULL
                """, Integer.class, sessionId));
        assertEquals(HttpStatus.CONFLICT, status(() -> publication.publish(sessionId, seniorName)));
        Timestamp persistedPublishedAt = jdbc.queryForObject(
                "SELECT published_at FROM examination_attempts WHERE id = ?", Timestamp.class,
                attemptIds[1]);
        assertNotNull(persistedPublishedAt);
        assertTrue(Duration.between(confirmation.publishedAt(), persistedPublishedAt.toInstant())
                        .abs().compareTo(Duration.ofMillis(1)) < 0,
                "Publication timestamp must match the persisted value within PostgreSQL rounding precision");
        specialResults.recordWithheld(sessionId,
                new ExaminationWithheldDecisionRequest(numbers[1], "CLEARED"), seniorName);
        assertEquals("PUBLISHED", jdbc.queryForObject(
                "SELECT publication_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[1]));
    }

    @ParameterizedTest
    @ValueSource(strings = {"NORMAL_MARKS", "WH_MARKS", "WH_CALCULATED", "WH_OFFICIAL",
            "INVALID_OFFICIAL", "ABSENT_MARKS"})
    void refusesIncompleteOrInconsistentSessionWithoutPartialPublication(String problem) {
        switch (problem) {
            case "NORMAL_MARKS" -> jdbc.update("UPDATE examination_attempts SET marks = NULL WHERE id = ?", attemptIds[0]);
            case "WH_MARKS" -> jdbc.update("UPDATE examination_attempts SET marks = NULL WHERE id = ?", attemptIds[1]);
            case "WH_CALCULATED" -> jdbc.update("UPDATE examination_attempts SET calculated_grade = NULL WHERE id = ?", attemptIds[1]);
            case "WH_OFFICIAL" -> jdbc.update("UPDATE examination_attempts SET official_grade = NULL WHERE id = ?", attemptIds[1]);
            case "INVALID_OFFICIAL" -> jdbc.update("UPDATE examination_attempts SET official_grade = 'C' WHERE id = ?", attemptIds[0]);
            default -> jdbc.update("UPDATE examination_attempts SET marks = 42 WHERE id = ?", attemptIds[2]);
        }
        var review = publication.preview(sessionId, seniorName);
        assertFalse(review.canPublish());
        assertFalse(review.problems().isEmpty());
        assertEquals(HttpStatus.CONFLICT, status(() -> publication.publish(sessionId, seniorName)));
        assertEquals(0, countPublished());
    }

    @Test
    void rejectsUncompletedAttendanceAndMixedPublicationWithoutRewritingHistory() {
        jdbc.update("""
                UPDATE examination_sessions SET attendance_status = 'NOT_COMPLETED',
                    attendance_completed_by = NULL, attendance_completed_at = NULL WHERE id = ?
                """, sessionId);
        assertEquals(HttpStatus.CONFLICT, status(() -> publication.publish(sessionId, seniorName)));
        jdbc.update("""
                UPDATE examination_sessions SET attendance_status = 'COMPLETED',
                    attendance_completed_by = ?, attendance_completed_at = CURRENT_TIMESTAMP WHERE id = ?
                """, juniorId, sessionId);
        jdbc.update("""
                UPDATE examination_attempts SET publication_status = 'PUBLISHED',
                    published_by = ?, published_at = CURRENT_TIMESTAMP WHERE id = ?
                """, seniorId, attemptIds[0]);
        Timestamp original = jdbc.queryForObject(
                "SELECT published_at FROM examination_attempts WHERE id = ?", Timestamp.class, attemptIds[0]);
        assertEquals("MIXED", publication.preview(sessionId, seniorName).publicationState());
        assertEquals(HttpStatus.CONFLICT, status(() -> publication.publish(sessionId, seniorName)));
        assertEquals(1, countPublished());
        assertEquals(original, jdbc.queryForObject(
                "SELECT published_at FROM examination_attempts WHERE id = ?", Timestamp.class, attemptIds[0]));
    }

    @Test
    void refusesPublicationWhenAnEligibleCandidateHasNoAttempt() {
        jdbc.update("DELETE FROM examination_attempts WHERE id = ?", attemptIds[1]);
        var review = publication.preview(sessionId, seniorName);
        assertFalse(review.canPublish());
        assertTrue(review.problems().stream().anyMatch(problem ->
                numbers[1].equals(problem.registrationNumber())
                        && problem.message().contains("no examination attempt")));
        assertEquals(HttpStatus.CONFLICT, status(() -> publication.publish(sessionId, seniorName)));
        assertEquals(0, countPublished());
    }

    @Test
    void importsWhMarksThroughNormalExcelWorkflowAndNeverOverwritesThem() throws Exception {
        jdbc.update("UPDATE examination_attempts SET marks = NULL, calculated_grade = NULL, official_grade = NULL WHERE id IN (?, ?)",
                attemptIds[0], attemptIds[1]);
        var invalid = new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, numbers[0], "87"),
                new ExaminationMarksRowsRequest.Row(3, numbers[1], "92.5")));
        var file = workbook(numbers[0], "87", numbers[1], "92.5");
        assertFalse(importService.preview(sessionId, file, juniorName).canSave());
        assertThrows(ExaminationMarksValidationException.class,
                () -> importService.save(sessionId, invalid, juniorName));
        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?
                    AND attendance_status = 'PRESENT' AND marks IS NOT NULL
                """, Integer.class, sessionId));
        var valid = new ExaminationMarksRowsRequest(List.of(
                new ExaminationMarksRowsRequest.Row(2, numbers[0], "87"),
                new ExaminationMarksRowsRequest.Row(3, numbers[1], "92")));
        assertEquals(2, importService.save(sessionId, valid, juniorName).savedCount());
        assertEquals("UNDER_INVESTIGATION", jdbc.queryForObject(
                "SELECT withheld_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[1]));
        assertEquals("UNPUBLISHED", jdbc.queryForObject(
                "SELECT publication_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[1]));
        assertEquals(new BigDecimal("92.00"), jdbc.queryForObject(
                "SELECT marks FROM examination_attempts WHERE id = ?", BigDecimal.class, attemptIds[1]));
        assertThrows(ExaminationMarksValidationException.class,
                () -> importService.save(sessionId, valid, juniorName));
        assertTrue(publication.preview(sessionId, seniorName).canPublish());
    }

    @Test
    void serializesConcurrentPublicationAndRejectsTheSecondRequest() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            Callable<Integer> task = () -> {
                start.await();
                try {
                    publication.publish(sessionId, seniorName);
                    return 200;
                } catch (ResponseStatusException error) {
                    return error.getStatusCode().value();
                }
            };
            var first = executor.submit(task);
            var second = executor.submit(task);
            start.countDown();
            assertEquals(List.of(200, 409), List.of(first.get(30, TimeUnit.SECONDS),
                    second.get(30, TimeUnit.SECONDS)).stream().sorted().toList());
            assertEquals(2, countPublished());
        }
    }

    private MockMultipartFile workbook(String firstNumber, String firstMarks,
                                       String secondNumber, String secondMarks) throws Exception {
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("Marks");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("registration_number");
            header.createCell(1).setCellValue("marks");
            var first = sheet.createRow(1);
            first.createCell(0).setCellValue(firstNumber);
            first.createCell(1).setCellValue(firstMarks);
            var second = sheet.createRow(2);
            second.createCell(0).setCellValue(secondNumber);
            second.createCell(1).setCellValue(secondMarks);
            book.write(out);
            return new MockMultipartFile("file", "marks.xlsx", null, out.toByteArray());
        }
    }

    private long user(String name, String role) {
        return jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', ?, true, false) RETURNING id
                """, Long.class, name, role);
    }

    private int countPublished() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?
                    AND publication_status = 'PUBLISHED'
                """, Integer.class, sessionId);
    }

    private HttpStatus status(Runnable action) {
        return (HttpStatus) assertThrows(ResponseStatusException.class, action::run).getStatusCode();
    }

    private void assertTestDatabase() throws SQLException {
        try (var connection = dataSource.getConnection()) {
            assertEquals("ferp_test", connection.getCatalog(), "Tests must only use ferp_test");
        }
    }
}
