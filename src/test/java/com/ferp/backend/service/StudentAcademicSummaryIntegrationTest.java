package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationMarksCorrectionRequest;
import com.ferp.backend.dto.ExaminationWithheldDecisionRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class StudentAcademicSummaryIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StudentAcademicSummaryService summary;
    @Autowired private ExaminationMarksCorrectionService correction;
    @Autowired private ExaminationSpecialResultsService specialResults;

    private long juniorId;
    private long seniorId;
    private long accountA;
    private long accountB;
    private long programmeId;
    private long studentA;
    private long studentB;
    private long firstModule;
    private long secondModule;
    private long fourthModule;
    private long firstSession;
    private long secondSession;
    private long firstAttemptA;
    private long firstRegistrationA;
    private String nameA;
    private String nameB;
    private String seniorName;
    private String numberA;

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
            for (int i = 0; i < 4; i++) {
                letters.append((char) ('A' + Character.digit(token.charAt(i), 16)));
            }
            code = letters.toString();
            prefix = code.substring(0, 2);
            phoneBase = Math.abs(token.hashCode() % 99999990);
        } while (jdbc.queryForObject("""
                SELECT COUNT(*) FROM degree_programmes
                WHERE programme_code = ? OR registration_prefix = ?
                """, Long.class, code, prefix) != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM course_modules WHERE module_code IN (?, ?, ?)",
                Long.class, code + " 11013", code + " 12012", code + " 42014") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE registration_number LIKE ?",
                Long.class, prefix + "/2021/%") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE phone_number BETWEEN ? AND ?",
                Long.class, "07" + String.format("%08d", phoneBase),
                "07" + String.format("%08d", phoneBase + 1)) != 0);
        nameA = "summary-student-a-" + token;
        nameB = "summary-student-b-" + token;
        seniorName = "summary-senior-" + token;
        numberA = prefix + "/2021/001";
        juniorId = user("summary-junior-" + token, "JUNIOR_STAFF");
        seniorId = user(seniorName, "SENIOR_STAFF");
        accountA = user(nameA, "STUDENT");
        accountB = user(nameB, "STUDENT");
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Summary test programme', 3, ?) RETURNING id
                """, Long.class, code, prefix);
        studentA = student(numberA, token + "a@stu.kln.ac.lk", phoneBase, accountA);
        studentB = student(prefix + "/2021/002", token + "b@stu.kln.ac.lk",
                phoneBase + 1, accountB);
        firstModule = module(code + " 11013", 1, 1, 3);
        secondModule = module(code + " 12012", 1, 2, 2);
        fourthModule = module(code + " 42014", 4, 2, 4);
        long firstA = registration(studentA, "2021/2022", 1, firstModule, "ACTIVE");
        firstRegistrationA = firstA;
        registration(studentA, "2022/2023", 2, firstModule, "ACTIVE");
        long secondA = registration(studentA, "2021/2022", 1, secondModule, "ACTIVE");
        long fourthA = registration(studentA, "2024/2025", 4, fourthModule, "ACTIVE");
        long firstB = registration(studentB, "2021/2022", 1, firstModule, "ACTIVE");
        registration(studentB, "2021/2022", 1, secondModule, "DROPPED");
        long fourthB = registration(studentB, "2024/2025", 4, fourthModule, "ACTIVE");
        firstSession = session(firstModule, "2021/2022", 1);
        secondSession = session(secondModule, "2021/2022", 2);
        long fourthSession = session(fourthModule, "2024/2025", 2);
        firstAttemptA = attempt(firstA, firstSession, 35, "C-", "NONE", true);
        attempt(firstB, firstSession, 75, "A", "NONE", true);
        attempt(secondA, secondSession, 90, "A+", "UNDER_INVESTIGATION", true);
        attempt(fourthA, fourthSession, 75, "A", "NONE", true);
        attempt(fourthB, fourthSession, 75, "A", "NONE", true);
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (juniorId == 0) return;
        assertTestDatabase();
        jdbc.update("""
                DELETE FROM examination_attempts WHERE examination_session_id IN
                (SELECT id FROM examination_sessions WHERE module_id IN (?, ?, ?))
                """, firstModule, secondModule, fourthModule);
        jdbc.update("""
                DELETE FROM repeat_medical_registrations WHERE examination_session_id IN
                (SELECT id FROM examination_sessions WHERE module_id IN (?, ?, ?))
                """, firstModule, secondModule, fourthModule);
        jdbc.update("DELETE FROM examination_sessions WHERE module_id IN (?, ?, ?)",
                firstModule, secondModule, fourthModule);
        jdbc.update("DELETE FROM student_module_registrations WHERE module_id IN (?, ?, ?)",
                firstModule, secondModule, fourthModule);
        jdbc.update("DELETE FROM student_annual_registrations WHERE student_id IN (?, ?)",
                studentA, studentB);
        jdbc.update("DELETE FROM students WHERE id IN (?, ?)", studentA, studentB);
        jdbc.update("DELETE FROM course_modules WHERE module_id IN (?, ?, ?)",
                firstModule, secondModule, fourthModule);
        jdbc.update("DELETE FROM degree_programmes WHERE id = ?", programmeId);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)", juniorId, seniorId,
                accountA, accountB);
    }

    @Test
    void deduplicatesRegistrationsAndIsolatesStudentsAndFourthYear() {
        long repeatSession = session(firstModule, "2023/2024", 1);
        jdbc.update("""
                INSERT INTO repeat_medical_registrations(student_module_registration_id,
                    examination_session_id, registration_type, registration_status, created_by)
                VALUES (?, ?, 'REPEAT', 'REGISTERED', ?)
                """, firstRegistrationA, repeatSession, juniorId);
        var a = summary.getOwnSummary(nameA, null, null);
        assertEquals(5, a.totals().registeredCredits());
        assertEquals(0, a.totals().earnedCredits());
        assertEquals(2, a.totals().registeredModules());
        assertEquals(3, a.years().getFirst().semesters().getFirst().totals().registeredCredits());
        assertEquals(2, a.years().getFirst().semesters().getLast().totals().registeredCredits());
        assertEquals(HttpStatus.FORBIDDEN, status(() -> summary.getOwnSummary(nameA, 4, null)));

        var b = summary.getOwnSummary(nameB, null, null);
        assertEquals(3, b.totals().registeredCredits());
        assertEquals(3, b.totals().earnedCredits());
        assertEquals(1, b.totals().registeredModules());
        jdbc.update("UPDATE students SET fourth_year_display_enabled = true WHERE id = ?", studentB);
        assertEquals(7, summary.getOwnSummary(nameB, null, null).totals().earnedCredits());
        assertEquals(4, summary.getOwnSummary(nameB, 4, 2).totals().earnedCredits());
        assertEquals(0, summary.getOwnSummary(nameA, null, null).totals().earnedCredits());
    }

    @Test
    void reflectsPublishedCorrectionBothWaysAndWithheldClearance() {
        assertEquals(0, summary.getOwnSummary(nameA, 1, 1).totals().earnedCredits());
        var corrected = correction.correct(firstSession,
                new ExaminationMarksCorrectionRequest(numberA,
                        new BigDecimal("40"), new BigDecimal("35")), seniorName);
        assertEquals("C", corrected.correctedOfficialGrade());
        assertEquals(3, summary.getOwnSummary(nameA, 1, 1).totals().earnedCredits());
        correction.correct(firstSession,
                new ExaminationMarksCorrectionRequest(numberA,
                        new BigDecimal("35"), new BigDecimal("40")), seniorName);
        assertEquals(0, summary.getOwnSummary(nameA, 1, 1).totals().earnedCredits());
        assertEquals(0, summary.getOwnSummary(nameA, 1, 2).totals().earnedCredits());
        specialResults.recordWithheld(secondSession,
                new ExaminationWithheldDecisionRequest(numberA, "CLEARED"), seniorName);
        assertEquals(2, summary.getOwnSummary(nameA, 1, 2).totals().earnedCredits());
        assertEquals(2, summary.getOwnSummary(nameA, null, null).totals().earnedCredits());
    }

    @Test
    void keepsAnUnpublishedCorrectionOutOfEarnedCredits() {
        jdbc.update("""
                UPDATE examination_attempts SET publication_status = 'UNPUBLISHED',
                    published_by = NULL, published_at = NULL WHERE id = ?
                """, firstAttemptA);
        correction.correct(firstSession,
                new ExaminationMarksCorrectionRequest(numberA,
                        new BigDecimal("40"), new BigDecimal("35")), seniorName);
        assertEquals("C", jdbc.queryForObject(
                "SELECT official_grade FROM examination_attempts WHERE id = ?",
                String.class, firstAttemptA));
        assertEquals(0, summary.getOwnSummary(nameA, 1, 1).totals().earnedCredits());
    }

    private long user(String username, String role) {
        return jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', ?, true, false) RETURNING id
                """, Long.class, username, role);
    }

    private long student(String number, String email, int phone, long account) {
        return jdbc.queryForObject("""
                INSERT INTO students(registration_number, name_with_initials, full_name,
                    university_email, phone_number, degree_programme_id, intake_academic_year, user_account_id)
                VALUES (?, 'S. Student', 'Summary Student', ?, ?, ?, '2021/2022', ?) RETURNING id
                """, Long.class, number, email, "07" + String.format("%08d", phone),
                programmeId, account);
    }

    private long module(String code, int year, int semester, int credits) {
        return jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Summary test module', ?, ?, ?) RETURNING module_id
                """, Long.class, code, year, semester, credits);
    }

    private long registration(long student, String year, int level, long module, String status) {
        var existing = jdbc.queryForList("""
                SELECT id FROM student_annual_registrations WHERE student_id = ? AND academic_year = ?
                """, Long.class, student, year);
        Long annual = existing.isEmpty() ? null : existing.getFirst();
        if (annual == null) {
            annual = jdbc.queryForObject("""
                    INSERT INTO student_annual_registrations(student_id, academic_year,
                        academic_level, created_by) VALUES (?, ?, ?, ?) RETURNING id
                    """, Long.class, student, year, level, juniorId);
        }
        return jdbc.queryForObject("""
                INSERT INTO student_module_registrations(annual_registration_id, module_id,
                    registration_category, registration_status, created_by)
                VALUES (?, ?, 'COMPULSORY', ?, ?) RETURNING id
                """, Long.class, annual, module, status, juniorId);
    }

    private long session(long module, String year, int semester) {
        return jdbc.queryForObject("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester,
                    attendance_status, attendance_completed_by, attendance_completed_at, created_by)
                VALUES (?, ?, ?, 'COMPLETED', ?, CURRENT_TIMESTAMP, ?) RETURNING id
                """, Long.class, module, year, semester, juniorId, juniorId);
    }

    private long attempt(long registration, long session, int marks, String grade,
            String withheld, boolean published) {
        return jdbc.queryForObject("""
                INSERT INTO examination_attempts(student_module_registration_id,
                    examination_session_id, attempt_number, attempt_type, attendance_status,
                    marks, calculated_grade, official_grade, withheld_status,
                    publication_status, published_by, published_at, created_by)
                VALUES (?, ?, 1, 'INITIAL', 'PRESENT', ?, ?, ?, ?, ?, ?,
                    CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE NULL END, ?) RETURNING id
                """, Long.class, registration, session, marks, grade, grade, withheld,
                published ? "PUBLISHED" : "UNPUBLISHED", published ? seniorId : null,
                published, juniorId);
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
