package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationMedicalDecisionRequest;
import com.ferp.backend.dto.ExaminationWithheldDecisionRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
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
class ExaminationSpecialResultsIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ExaminationSpecialResultsService service;

    private long juniorId;
    private long seniorId;
    private long programmeId;
    private long moduleId;
    private long sessionId;
    private final long[] originals = new long[2];
    private final long[] attemptIds = new long[2];
    private final String[] numbers = new String[2];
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
                "07" + String.format("%08d", phoneBase + 1)) != 0);
        juniorName = "special-junior-" + token;
        seniorName = "special-senior-" + token;
        juniorId = user(juniorName, "JUNIOR_STAFF");
        seniorId = user(seniorName, "SENIOR_STAFF");
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Special results test programme', 4, ?) RETURNING id
                """, Long.class, code, prefix);
        moduleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Special results test module', 1, 2, 2) RETURNING module_id
                """, Long.class, code + " 12012");
        for (int i = 0; i < 2; i++) {
            numbers[i] = prefix + "/2021/" + String.format("%03d", i + 1);
            long studentId = jdbc.queryForObject("""
                    INSERT INTO students(registration_number, name_with_initials, full_name,
                        university_email, phone_number, degree_programme_id, intake_academic_year)
                    VALUES (?, 'S. Candidate', 'Special Candidate', ?, ?, ?, '2021/2022') RETURNING id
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
        sessionId = insertSession("2024/2025");
        attemptIds[0] = insertAttempt(sessionId, originals[0], null, 1, "INITIAL", "ABSENT");
        attemptIds[1] = insertAttempt(sessionId, originals[1], null, 1, "INITIAL", "PRESENT");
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

    @ParameterizedTest
    @ValueSource(strings = {"APPROVED", "REJECTED"})
    void recordsOnlyFinalMedicalDecisionsWithoutCreatingAttempts(String decision) {
        int before = countAttempts();
        var result = service.recordMedical(sessionId, medical(decision), juniorName);
        assertTrue(result.changed());
        assertEquals(decision, result.medicalStatus());
        assertFalse(service.recordMedical(sessionId, medical(decision), juniorName).changed());
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordMedical(sessionId,
                medical(decision.equals("APPROVED") ? "REJECTED" : "APPROVED"), juniorName)));
        assertEquals(before, countAttempts());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM repeat_medical_registrations WHERE examination_session_id = ?",
                Integer.class, sessionId));
        assertEquals(List.of("ABSENT", decision, "NONE", "UNPUBLISHED"), jdbc.queryForObject("""
                SELECT attendance_status, medical_status, withheld_status, publication_status
                FROM examination_attempts WHERE id = ?
                """, (rs, row) -> List.of(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4)), attemptIds[0]));
        assertEquals(juniorId, jdbc.queryForObject(
                "SELECT updated_by FROM examination_attempts WHERE id = ?", Long.class, attemptIds[0]));
        assertEquals("NOT_APPLIED", jdbc.queryForObject(
                "SELECT medical_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[1]));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLEARED", "PENALTY_CONFIRMED"})
    void recordsWithheldTransitionsWithoutChangingMarksOrOtherStudents(String finalStatus) {
        jdbc.update("UPDATE examination_attempts SET marks = 94.00, calculated_grade = 'A+', official_grade = 'A+' WHERE id = ?",
                attemptIds[1]);
        assertEquals("UNDER_INVESTIGATION", service.recordWithheld(sessionId,
                withheld("UNDER_INVESTIGATION"), seniorName).withheldStatus());
        var timestamp = jdbc.queryForObject("SELECT updated_at FROM examination_attempts WHERE id = ?",
                java.sql.Timestamp.class, attemptIds[1]);
        assertFalse(service.recordWithheld(sessionId, withheld("UNDER_INVESTIGATION"), seniorName)
                .changed());
        assertEquals(timestamp, jdbc.queryForObject("SELECT updated_at FROM examination_attempts WHERE id = ?",
                java.sql.Timestamp.class, attemptIds[1]));
        assertEquals(finalStatus, service.recordWithheld(sessionId, withheld(finalStatus), seniorName)
                .withheldStatus());
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordWithheld(sessionId,
                withheld(finalStatus.equals("CLEARED") ? "PENALTY_CONFIRMED" : "CLEARED"), seniorName)));
        assertEquals(new BigDecimal("94.00"), jdbc.queryForObject(
                "SELECT marks FROM examination_attempts WHERE id = ?", BigDecimal.class, attemptIds[1]));
        assertEquals(List.of("A+", "A+", "NOT_APPLIED", finalStatus, "UNPUBLISHED"),
                jdbc.queryForObject("""
                    SELECT calculated_grade, official_grade, medical_status, withheld_status,
                        publication_status FROM examination_attempts WHERE id = ?
                    """, (rs, row) -> List.of(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5)), attemptIds[1]));
        assertEquals(seniorId, jdbc.queryForObject(
                "SELECT updated_by FROM examination_attempts WHERE id = ?", Long.class, attemptIds[1]));
        assertEquals("NONE", jdbc.queryForObject(
                "SELECT withheld_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[0]));
    }

    @Test
    void blocksInvalidInputsRolesAndAttendanceWithoutPartialChanges() {
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.recordMedical(sessionId, medical("APPROVED"), seniorName)));
        assertEquals(HttpStatus.FORBIDDEN, status(() -> service.recordWithheld(sessionId,
                withheld("UNDER_INVESTIGATION"), juniorName)));
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> service.recordMedical(sessionId, medical("PENDING"), juniorName)));
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.recordMedical(sessionId,
                        new ExaminationMedicalDecisionRequest(numbers[1], "APPROVED"), juniorName)));
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordWithheld(sessionId,
                new ExaminationWithheldDecisionRequest(numbers[0], "UNDER_INVESTIGATION"), seniorName)));
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.recordWithheld(sessionId, withheld("CLEARED"), seniorName)));
        assertEquals(HttpStatus.NOT_FOUND, status(() -> service.recordMedical(sessionId,
                new ExaminationMedicalDecisionRequest(numbers[0].substring(0, 8) + "099", "APPROVED"),
                juniorName)));
        assertEquals("NOT_APPLIED", jdbc.queryForObject(
                "SELECT medical_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[0]));
        assertEquals("NONE", jdbc.queryForObject(
                "SELECT withheld_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[1]));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET medical_status = 'PENDING' WHERE id = ?", attemptIds[0]));
    }

    @Test
    void rejectsDecisionsThatConflictWithExistingSubsequentAttempts() {
        long nextSession = insertSession("2025/2026");
        long medicalRegistration = registration(nextSession, originals[0], "MEDICAL");
        long followUp = insertAttempt(nextSession, originals[0], medicalRegistration, 2,
                "MEDICAL_FOLLOW_UP", "PRESENT");
        assertEquals(HttpStatus.CONFLICT,
                status(() -> service.recordMedical(sessionId, medical("REJECTED"), juniorName)));
        assertEquals("NOT_APPLIED", jdbc.queryForObject(
                "SELECT medical_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[0]));
        jdbc.update("DELETE FROM examination_attempts WHERE id = ?", followUp);
        jdbc.update("DELETE FROM repeat_medical_registrations WHERE id = ?", medicalRegistration);
        long repeatRegistration = registration(nextSession, originals[1], "REPEAT");
        long repeat = insertAttempt(nextSession, originals[1], repeatRegistration, 2,
                "ORDINARY_REPEAT", "PRESENT");
        service.recordWithheld(sessionId, withheld("UNDER_INVESTIGATION"), seniorName);
        assertEquals(HttpStatus.CONFLICT, status(() -> service.recordWithheld(sessionId,
                withheld("PENALTY_CONFIRMED"), seniorName)));
        assertEquals("UNDER_INVESTIGATION", jdbc.queryForObject(
                "SELECT withheld_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[1]));
        assertEquals("ORDINARY_REPEAT", jdbc.queryForObject(
                "SELECT attempt_type FROM examination_attempts WHERE id = ?", String.class, repeat));
    }

    private ExaminationMedicalDecisionRequest medical(String status) {
        return new ExaminationMedicalDecisionRequest(numbers[0], status);
    }

    private ExaminationWithheldDecisionRequest withheld(String status) {
        return new ExaminationWithheldDecisionRequest(numbers[1], status);
    }

    private long user(String name, String role) {
        return jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', ?, true, false) RETURNING id
                """, Long.class, name, role);
    }

    private long insertSession(String year) {
        return jdbc.queryForObject("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester,
                    attendance_status, attendance_completed_by, attendance_completed_at, created_by)
                VALUES (?, ?, 2, 'COMPLETED', ?, CURRENT_TIMESTAMP, ?) RETURNING id
                """, Long.class, moduleId, year, juniorId, juniorId);
    }

    private long registration(long session, long original, String type) {
        return jdbc.queryForObject("""
                INSERT INTO repeat_medical_registrations(student_module_registration_id,
                    examination_session_id, registration_type, registration_status, created_by)
                VALUES (?, ?, ?, 'REGISTERED', ?) RETURNING id
                """, Long.class, original, session, type, juniorId);
    }

    private long insertAttempt(long session, long original, Long registration, int number,
            String type, String attendance) {
        return jdbc.queryForObject("""
                INSERT INTO examination_attempts(student_module_registration_id,
                    examination_session_id, repeat_medical_registration_id, attempt_number,
                    attempt_type, attendance_status, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, original, session, registration, number, type, attendance, juniorId);
    }

    private int countAttempts() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM examination_attempts WHERE student_module_registration_id IN (?, ?)",
                Integer.class, originals[0], originals[1]);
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
