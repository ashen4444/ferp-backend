package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationMarksRowsRequest;
import com.ferp.backend.exception.ExaminationMarksValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class ExaminationMarksImportIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ExaminationMarksImportService service;

    private long staffId;
    private long programmeId;
    private long moduleId;
    private long currentSession;
    private final long[] originals = new long[3];
    private final String[] numbers = new String[3];
    private String username;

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
                "07" + String.format("%08d", phoneBase + 2)) != 0);
        username = "marks-test-" + token;
        staffId = jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', 'JUNIOR_STAFF', true, false) RETURNING id
                """, Long.class, username);
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Marks test programme', 4, ?) RETURNING id
                """, Long.class, code, prefix);
        moduleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Marks test module', 1, 2, 2) RETURNING module_id
                """, Long.class, code + " 12012");
        for (int i = 0; i < originals.length; i++) {
            numbers[i] = prefix + "/2021/" + String.format("%03d", i + 1);
            long studentId = jdbc.queryForObject("""
                    INSERT INTO students(registration_number, name_with_initials, full_name,
                        university_email, phone_number, degree_programme_id, intake_academic_year)
                    VALUES (?, 'M. Candidate', 'Marks Candidate', ?, ?, ?, '2021/2022') RETURNING id
                    """, Long.class, numbers[i], token + i + "@stu.kln.ac.lk",
                    "07" + String.format("%08d", phoneBase + i), programmeId);
            long annualId = jdbc.queryForObject("""
                    INSERT INTO student_annual_registrations(student_id, academic_year, academic_level, created_by)
                    VALUES (?, ?, 1, ?) RETURNING id
                    """, Long.class, studentId, i < 2 ? "2024/2025" : "2023/2024", staffId);
            originals[i] = jdbc.queryForObject("""
                    INSERT INTO student_module_registrations(annual_registration_id, module_id,
                        registration_category, registration_status, created_by)
                    VALUES (?, ?, 'COMPULSORY', 'ACTIVE', ?) RETURNING id
                    """, Long.class, annualId, moduleId, staffId);
        }
        currentSession = insertSession("2024/2025", true);
        insertAttempt(currentSession, originals[0], 1, "INITIAL", "PRESENT", null);
        insertAttempt(currentSession, originals[1], 1, "INITIAL", "PRESENT", null);
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (staffId == 0) return;
        assertTestDatabase();
        jdbc.update("DELETE FROM examination_attempts WHERE examination_session_id IN (SELECT id FROM examination_sessions WHERE module_id = ?)", moduleId);
        jdbc.update("DELETE FROM repeat_medical_registrations WHERE examination_session_id IN (SELECT id FROM examination_sessions WHERE module_id = ?)", moduleId);
        jdbc.update("DELETE FROM examination_sessions WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM student_module_registrations WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM student_annual_registrations WHERE student_id IN (SELECT id FROM students WHERE degree_programme_id = ?)", programmeId);
        jdbc.update("DELETE FROM students WHERE degree_programme_id = ?", programmeId);
        jdbc.update("DELETE FROM course_modules WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM degree_programmes WHERE id = ?", programmeId);
        jdbc.update("DELETE FROM users WHERE id = ?", staffId);
    }

    @Test
    void validatesWithoutWritingThenSavesUnpublishedMarksAndRejectsStaleSave() {
        var rows = rows(row(2, numbers[0], "84.00"), row(3, numbers[1], "94"));
        var preview = service.validateEdited(currentSession, rows, username);
        assertTrue(preview.canSave());
        assertEquals("A", preview.rows().getFirst().officialGrade());
        assertEquals(0, countSaved(currentSession));
        var response = service.save(currentSession, rows, username);
        assertEquals(2, response.savedCount());
        assertEquals("UNPUBLISHED", response.publicationStatus());
        assertEquals(2, countSaved(currentSession));
        assertEquals(new BigDecimal("84.00"), jdbc.queryForObject("""
                SELECT marks FROM examination_attempts WHERE examination_session_id = ?
                    AND student_module_registration_id = ?
                """, BigDecimal.class, currentSession, originals[0]));
        assertEquals(2, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?
                    AND calculated_grade = official_grade AND publication_status = 'UNPUBLISHED'
                    AND published_by IS NULL AND published_at IS NULL AND updated_by = ?
                """, Integer.class, currentSession, staffId));
        ExaminationMarksValidationException stale = assertThrows(
                ExaminationMarksValidationException.class,
                () -> service.save(currentSession, rows, username));
        assertEquals(409, stale.getStatus().value());
        assertEquals(2, countSaved(currentSession));
    }

    @Test
    void rejectsInvalidAndMissingPresentRowsWithoutPartialSave() {
        var missing = service.validateEdited(currentSession, rows(row(2, numbers[0], "50")), username);
        assertFalse(missing.canSave());
        assertEquals(numbers[1], missing.missingPresentCandidates().getFirst().registrationNumber());
        assertThrows(ExaminationMarksValidationException.class,
                () -> service.save(currentSession, rows(row(2, numbers[0], "50")), username));
        var invalid = rows(row(2, numbers[0], "75"), row(3, numbers[1], "84.50"));
        assertFalse(service.validateEdited(currentSession, invalid, username).canSave());
        assertThrows(ExaminationMarksValidationException.class,
                () -> service.save(currentSession, invalid, username));
        assertEquals(0, countSaved(currentSession));
        jdbc.update("UPDATE examination_attempts SET attendance_status = 'ABSENT', medical_status = 'APPROVED' WHERE examination_session_id = ? AND student_module_registration_id = ?",
                currentSession, originals[1]);
        var absent = service.validateEdited(currentSession,
                rows(row(2, numbers[0], "75"), row(3, numbers[1], "75")), username);
        assertFalse(absent.canSave());
        assertTrue(absent.rows().getLast().errors().stream().anyMatch(error -> error.contains("Absent")));
        assertEquals(0, countSaved(currentSession));
        jdbc.update("""
                UPDATE examination_sessions SET attendance_status = 'NOT_COMPLETED',
                    attendance_completed_by = NULL, attendance_completed_at = NULL WHERE id = ?
                """, currentSession);
        assertThrows(ResponseStatusException.class,
                () -> service.validateEdited(currentSession, rows(row(2, numbers[0], "75")), username));
    }

    @Test
    void savesWithheldAvailableMarksAndReportsUnavailableMarksWithoutBlockingOthers() {
        jdbc.update("UPDATE examination_attempts SET withheld_status = 'UNDER_INVESTIGATION' WHERE examination_session_id = ? AND student_module_registration_id = ?",
                currentSession, originals[1]);
        var onlyOrdinary = rows(row(2, numbers[0], "70"));
        var preview = service.validateEdited(currentSession, onlyOrdinary, username);
        assertTrue(preview.canSave());
        assertFalse(preview.missingPresentCandidates().getFirst().blocksSave());
        service.save(currentSession, onlyOrdinary, username);
        service.save(currentSession, rows(row(2, numbers[1], "80")), username);
        assertEquals(2, countSaved(currentSession));
        assertEquals("UNDER_INVESTIGATION", jdbc.queryForObject("""
                SELECT withheld_status FROM examination_attempts
                WHERE examination_session_id = ? AND student_module_registration_id = ?
                """, String.class, currentSession, originals[1]));
        assertEquals(2, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?
                    AND publication_status = 'UNPUBLISHED'
                """, Integer.class, currentSession));
    }

    @ParameterizedTest
    @CsvSource({
            "ORDINARY_REPEAT, REPEAT, PRESENT, NOT_APPLIED, NONE, C",
            "WH_REPEAT, REPEAT, PRESENT, NOT_APPLIED, PENALTY_CONFIRMED, C",
            "MEDICAL_FOLLOW_UP, MEDICAL, ABSENT, APPROVED, NONE, A+"
    })
    void appliesAttemptTypeRulesWithoutChangingMarks(String attemptType, String registrationType,
            String priorAttendance, String priorMedical, String priorWithheld, String official) {
        long previous = insertSession("2023/2024", true);
        insertAttempt(previous, originals[2], 1, "INITIAL", priorAttendance, null);
        jdbc.update("""
                UPDATE examination_attempts SET medical_status = ?, withheld_status = ?
                WHERE examination_session_id = ? AND student_module_registration_id = ?
                """, priorMedical, priorWithheld, previous, originals[2]);
        long registration = jdbc.queryForObject("""
                INSERT INTO repeat_medical_registrations(student_module_registration_id,
                    examination_session_id, registration_type, registration_status, created_by)
                VALUES (?, ?, ?, 'REGISTERED', ?) RETURNING id
                """, Long.class, originals[2], currentSession, registrationType, staffId);
        insertAttempt(currentSession, originals[2], 2, attemptType, "PRESENT", registration);
        var rows = rows(row(2, numbers[0], "85"), row(3, numbers[1], "50"),
                row(4, numbers[2], "94"));
        assertTrue(service.validateEdited(currentSession, rows, username).canSave());
        service.save(currentSession, rows, username);
        assertEquals(List.of("94.00", "A+", official, "UNPUBLISHED"), jdbc.queryForObject("""
                SELECT marks, calculated_grade, official_grade, publication_status
                FROM examination_attempts WHERE examination_session_id = ?
                    AND student_module_registration_id = ?
                """, (rs, n) -> List.of(rs.getBigDecimal(1).toPlainString(), rs.getString(2),
                        rs.getString(3), rs.getString(4)), currentSession, originals[2]));
    }

    private ExaminationMarksRowsRequest rows(ExaminationMarksRowsRequest.Row... rows) {
        return new ExaminationMarksRowsRequest(List.of(rows));
    }

    private ExaminationMarksRowsRequest.Row row(int excelRow, String number, String marks) {
        return new ExaminationMarksRowsRequest.Row(excelRow, number, marks);
    }

    private long insertSession(String year, boolean completed) {
        return jdbc.queryForObject("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester,
                    attendance_status, attendance_completed_by, attendance_completed_at, created_by)
                VALUES (?, ?, 2, ?, ?, ?, ?) RETURNING id
                """, Long.class, moduleId, year, completed ? "COMPLETED" : "NOT_COMPLETED",
                completed ? staffId : null, completed ? java.time.OffsetDateTime.now() : null, staffId);
    }

    private void insertAttempt(long session, long original, int number, String type,
            String attendance, Long registration) {
        jdbc.update("""
                INSERT INTO examination_attempts(student_module_registration_id,
                    examination_session_id, repeat_medical_registration_id, attempt_number,
                    attempt_type, attendance_status, medical_status, withheld_status, created_by)
                VALUES (?, ?, ?, ?, ?, ?, 'NOT_APPLIED', 'NONE', ?)
                """, original, session, registration, number, type, attendance, staffId);
    }

    private int countSaved(long session) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?
                    AND marks IS NOT NULL AND calculated_grade IS NOT NULL AND official_grade IS NOT NULL
                """, Integer.class, session);
    }

    private void assertTestDatabase() throws SQLException {
        try (var connection = dataSource.getConnection()) {
            assertEquals("ferp_test", connection.getCatalog(), "Tests must only use ferp_test");
        }
    }
}
