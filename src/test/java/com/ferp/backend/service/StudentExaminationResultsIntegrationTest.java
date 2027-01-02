package com.ferp.backend.service;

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
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class StudentExaminationResultsIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StudentExaminationResultsService service;
    @Autowired private FourthYearDisplayService fourthYear;

    private long staffId;
    private long studentAccountA;
    private long studentAccountB;
    private long programmeA;
    private long programmeB;
    private long studentA;
    private long studentB;
    private long firstYearModule;
    private long fourthYearModule;
    private String accountNameA;
    private String accountNameB;
    private String firstCode;

    @BeforeEach
    void setUp() throws SQLException {
        assertTestDatabase();
        String token;
        String codeA;
        String codeB;
        String prefixA;
        String prefixB;
        int phoneBase;
        do {
            token = UUID.randomUUID().toString().replace("-", "");
            StringBuilder lettersA = new StringBuilder(4);
            StringBuilder lettersB = new StringBuilder(4);
            for (int i = 0; i < 4; i++) {
                lettersA.append((char) ('A' + Character.digit(token.charAt(i), 16)));
                lettersB.append((char) ('A' + Character.digit(token.charAt(i + 4), 16)));
            }
            codeA = lettersA.toString();
            codeB = lettersB.toString();
            prefixA = codeA.substring(0, 2);
            prefixB = codeB.substring(0, 2);
            phoneBase = Math.abs(token.hashCode() % 99999990);
        } while (codeA.equals(codeB) || prefixA.equals(prefixB)
                || jdbc.queryForObject("SELECT COUNT(*) FROM degree_programmes WHERE programme_code IN (?, ?) OR registration_prefix IN (?, ?)",
                Long.class, codeA, codeB, prefixA, prefixB) != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM course_modules WHERE module_code IN (?, ?)",
                Long.class, codeA + " 11011", codeA + " 42011") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE registration_number LIKE ? OR registration_number LIKE ?",
                Long.class, prefixA + "/2021/%", prefixB + "/2021/%") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE phone_number BETWEEN ? AND ?",
                Long.class, "07" + String.format("%08d", phoneBase),
                "07" + String.format("%08d", phoneBase + 1)) != 0);
        firstCode = codeA + " 11011";
        accountNameA = "result-student-a-" + token;
        accountNameB = "result-student-b-" + token;
        staffId = user("result-staff-" + token, "JUNIOR_STAFF");
        studentAccountA = user(accountNameA, "STUDENT");
        studentAccountB = user(accountNameB, "STUDENT");
        programmeA = programme(codeA, prefixA, 3);
        programmeB = programme(codeB, prefixB, 4);
        studentA = student(prefixA + "/2021/001", token + "a@stu.kln.ac.lk",
                phoneBase, programmeA, studentAccountA);
        studentB = student(prefixB + "/2021/001", token + "b@stu.kln.ac.lk",
                phoneBase + 1, programmeB, studentAccountB);
        firstYearModule = module(firstCode, "Original Year One Module", 1, 1);
        fourthYearModule = module(codeA + " 42011", "Advanced Year Four Module", 4, 2);
        long firstOriginal = original(studentA, "2021/2022", 1, firstYearModule);
        long fourthOriginalA = original(studentA, "2024/2025", 4, fourthYearModule);
        long fourthOriginalB = original(studentB, "2024/2025", 4, fourthYearModule);
        long firstSession = session(firstYearModule, "2021/2022", 1);
        long secondSession = session(firstYearModule, "2022/2023", 1);
        long thirdSession = session(firstYearModule, "2023/2024", 1);
        long fourthSession = session(fourthYearModule, "2024/2025", 2);
        attempt(firstOriginal, firstSession, null, 1, "INITIAL", "E", "E", "PUBLISHED");
        long secondRegistration = repeat(firstOriginal, secondSession);
        attempt(firstOriginal, secondSession, secondRegistration, 2,
                "ORDINARY_REPEAT", "A+", "C", "PUBLISHED");
        long thirdRegistration = repeat(firstOriginal, thirdSession);
        attempt(firstOriginal, thirdSession, thirdRegistration, 3,
                "ORDINARY_REPEAT", "A", "C", "UNPUBLISHED");
        attempt(fourthOriginalA, fourthSession, null, 1, "INITIAL", "A+", "A+", "PUBLISHED");
        attempt(fourthOriginalB, fourthSession, null, 1, "INITIAL", "B+", "B+", "PUBLISHED");
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (staffId == 0) return;
        assertTestDatabase();
        jdbc.update("DELETE FROM examination_attempts WHERE examination_session_id IN (SELECT id FROM examination_sessions WHERE module_id IN (?, ?))",
                firstYearModule, fourthYearModule);
        jdbc.update("DELETE FROM repeat_medical_registrations WHERE examination_session_id IN (SELECT id FROM examination_sessions WHERE module_id IN (?, ?))",
                firstYearModule, fourthYearModule);
        jdbc.update("DELETE FROM examination_sessions WHERE module_id IN (?, ?)", firstYearModule, fourthYearModule);
        jdbc.update("DELETE FROM student_module_registrations WHERE module_id IN (?, ?)", firstYearModule, fourthYearModule);
        jdbc.update("DELETE FROM student_annual_registrations WHERE student_id IN (?, ?)", studentA, studentB);
        jdbc.update("DELETE FROM students WHERE id IN (?, ?)", studentA, studentB);
        jdbc.update("DELETE FROM course_modules WHERE module_id IN (?, ?)", firstYearModule, fourthYearModule);
        jdbc.update("DELETE FROM degree_programmes WHERE id IN (?, ?)", programmeA, programmeB);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", staffId, studentAccountA, studentAccountB);
    }

    @Test
    void keepsThreeAttemptsUnderOriginalYearAndUsesEachSittingYear() {
        var result = service.getOwnResults(accountNameA, 1, 1);
        var rows = result.years().getFirst().semesters().getFirst().results();
        assertEquals(3, rows.size());
        assertEquals(List.of((short) 1, (short) 2, (short) 3),
                rows.stream().map(row -> row.attempt()).toList());
        assertEquals(List.of("2021/2022", "2022/2023", "2023/2024"),
                rows.stream().map(row -> row.examinationAcademicYear()).toList());
        assertEquals(List.of("Initial", "Ordinary Repeat", "Ordinary Repeat"),
                rows.stream().map(row -> row.attemptType()).toList());
        assertEquals(List.of("E", "C", "Pending"),
                rows.stream().map(row -> row.result()).toList());
        assertTrue(rows.stream().allMatch(row -> row.moduleCode().equals(firstCode)
                && row.courseModuleName().equals("Original Year One Module")));
    }

    @Test
    void isolatesAccountsAndAppliesFourthYearFlagWithoutChangingProgramme() {
        var first = service.getOwnResults(accountNameA, null, null);
        assertEquals(List.of(1, 2, 3), first.availableYears());
        assertEquals(HttpStatus.FORBIDDEN, status(() -> service.getOwnResults(accountNameA, 4, 2)));
        assertEquals(List.of(1, 2, 3, 4), service.getOwnResults(accountNameB, null, null)
                .availableYears());
        var otherStudentRow = service.getOwnResults(accountNameB, 4, 2).years().getFirst()
                .semesters().getFirst().results().getFirst();
        assertEquals("B+", otherStudentRow.result());
        fourthYear.updateDisplay(studentA, true);
        var ownFourth = service.getOwnResults(accountNameA, 4, 2).years().getFirst()
                .semesters().getFirst().results().getFirst();
        assertEquals("A+", ownFourth.result());
        assertEquals("Advanced Year Four Module", ownFourth.courseModuleName());
        assertEquals(programmeA, jdbc.queryForObject(
                "SELECT degree_programme_id FROM students WHERE id = ?", Long.class, studentA));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM students WHERE id = ? AND user_account_id = ?",
                Integer.class, studentA, studentAccountA));
        assertEquals(0, service.getOwnResults(accountNameB, 1, 1).years().getFirst()
                .semesters().getFirst().results().size());
    }

    @Test
    void rejectsUnlinkedAndInactiveAccountsWithoutLeakingOtherStudentRows() {
        jdbc.update("UPDATE students SET user_account_id = NULL WHERE id = ?", studentA);
        assertEquals(HttpStatus.NOT_FOUND,
                status(() -> service.getOwnResults(accountNameA, null, null)));
        jdbc.update("UPDATE students SET user_account_id = ? WHERE id = ?", studentAccountA, studentA);
        jdbc.update("UPDATE users SET is_active = false WHERE id = ?", studentAccountA);
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnResults(accountNameA, null, null)));
        jdbc.update("UPDATE users SET is_active = true, must_change_password = true WHERE id = ?",
                studentAccountA);
        assertEquals(HttpStatus.FORBIDDEN,
                status(() -> service.getOwnResults(accountNameA, null, null)));
        assertEquals("B+", service.getOwnResults(accountNameB, 4, 2).years().getFirst()
                .semesters().getFirst().results().getFirst().result());
    }

    private long user(String name, String role) {
        return jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', ?, true, false) RETURNING id
                """, Long.class, name, role);
    }

    private long programme(String code, String prefix, int duration) {
        return jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Result test programme', ?, ?) RETURNING id
                """, Long.class, code, duration, prefix);
    }

    private long student(String number, String email, int phone, long programme, long account) {
        return jdbc.queryForObject("""
                INSERT INTO students(registration_number, name_with_initials, full_name,
                    university_email, phone_number, degree_programme_id, intake_academic_year, user_account_id)
                VALUES (?, 'R. Student', 'Result Student', ?, ?, ?, '2021/2022', ?) RETURNING id
                """, Long.class, number, email, "07" + String.format("%08d", phone), programme, account);
    }

    private long module(String code, String name, int year, int semester) {
        return jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, ?, ?, ?, 1) RETURNING module_id
                """, Long.class, code, name, year, semester);
    }

    private long original(long student, String year, int level, long module) {
        long annual = jdbc.queryForObject("""
                INSERT INTO student_annual_registrations(student_id, academic_year, academic_level, created_by)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, student, year, level, staffId);
        return jdbc.queryForObject("""
                INSERT INTO student_module_registrations(annual_registration_id, module_id,
                    registration_category, registration_status, created_by)
                VALUES (?, ?, 'COMPULSORY', 'ACTIVE', ?) RETURNING id
                """, Long.class, annual, module, staffId);
    }

    private long session(long module, String year, int semester) {
        return jdbc.queryForObject("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester,
                    attendance_status, attendance_completed_by, attendance_completed_at, created_by)
                VALUES (?, ?, ?, 'COMPLETED', ?, CURRENT_TIMESTAMP, ?) RETURNING id
                """, Long.class, module, year, semester, staffId, staffId);
    }

    private long repeat(long original, long session) {
        return jdbc.queryForObject("""
                INSERT INTO repeat_medical_registrations(student_module_registration_id,
                    examination_session_id, registration_type, registration_status, created_by)
                VALUES (?, ?, 'REPEAT', 'REGISTERED', ?) RETURNING id
                """, Long.class, original, session, staffId);
    }

    private void attempt(long original, long session, Long registration, int number,
            String type, String calculated, String official, String publication) {
        jdbc.update("""
                INSERT INTO examination_attempts(student_module_registration_id,
                    examination_session_id, repeat_medical_registration_id, attempt_number,
                    attempt_type, attendance_status, marks, calculated_grade, official_grade,
                    publication_status, published_by, published_at, created_by)
                VALUES (?, ?, ?, ?, ?, 'PRESENT', 75, ?, ?, ?, ?,
                    CASE WHEN ? = 'PUBLISHED' THEN CURRENT_TIMESTAMP ELSE NULL END, ?)
                """, original, session, registration, number, type, calculated, official,
                publication, publication.equals("PUBLISHED") ? staffId : null, publication, staffId);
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
