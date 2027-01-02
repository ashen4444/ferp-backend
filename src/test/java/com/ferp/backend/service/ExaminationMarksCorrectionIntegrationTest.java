package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationMarksCorrectionPreviewRequest;
import com.ferp.backend.dto.ExaminationMarksCorrectionRequest;
import com.ferp.backend.dto.ExaminationWithheldDecisionRequest;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
@ActiveProfiles("test")
class ExaminationMarksCorrectionIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ExaminationMarksCorrectionService correction;
    @Autowired private StudentExaminationResultsService studentResults;
    @Autowired private ExaminationSpecialResultsService specialResults;
    @MockitoSpyBean private ExaminationAttemptRepository attemptRepository;

    private long juniorId;
    private long seniorId;
    private long studentAccountA;
    private long studentAccountB;
    private long programmeId;
    private long moduleId;
    private long sessionId;
    private final long[] originalIds = new long[3];
    private final long[] attemptIds = new long[3];
    private final String[] numbers = new String[3];
    private String seniorName;
    private String studentNameA;
    private String studentNameB;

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
        seniorName = "correction-senior-" + token;
        studentNameA = "correction-student-a-" + token;
        studentNameB = "correction-student-b-" + token;
        juniorId = user("correction-junior-" + token, "JUNIOR_STAFF");
        seniorId = user(seniorName, "SENIOR_STAFF");
        studentAccountA = user(studentNameA, "STUDENT");
        studentAccountB = user(studentNameB, "STUDENT");
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Correction test programme', 4, ?) RETURNING id
                """, Long.class, code, prefix);
        moduleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Correction test module', 1, 2, 2) RETURNING module_id
                """, Long.class, code + " 12012");
        for (int i = 0; i < 3; i++) {
            numbers[i] = prefix + "/2021/" + String.format("%03d", i + 1);
            Long linkedAccountId = null;
            if (i == 0) {
                linkedAccountId = studentAccountA;
            } else if (i == 1) {
                linkedAccountId = studentAccountB;
            }
            long studentId = jdbc.queryForObject("""
                    INSERT INTO students(registration_number, name_with_initials, full_name,
                        university_email, phone_number, degree_programme_id, intake_academic_year, user_account_id)
                    VALUES (?, 'C. Candidate', 'Correction Candidate', ?, ?, ?, '2021/2022', ?) RETURNING id
                    """, Long.class, numbers[i], token + i + "@stu.kln.ac.lk",
                    "07" + String.format("%08d", phoneBase + i), programmeId,
                    linkedAccountId);
            long annualId = jdbc.queryForObject("""
                    INSERT INTO student_annual_registrations(student_id, academic_year, academic_level, created_by)
                    VALUES (?, '2024/2025', 1, ?) RETURNING id
                    """, Long.class, studentId, juniorId);
            originalIds[i] = jdbc.queryForObject("""
                    INSERT INTO student_module_registrations(annual_registration_id, module_id,
                        registration_category, registration_status, created_by)
                    VALUES (?, ?, 'COMPULSORY', 'ACTIVE', ?) RETURNING id
                    """, Long.class, annualId, moduleId, juniorId);
        }
        sessionId = session("2024/2025");
        attemptIds[0] = attempt(sessionId, originalIds[0], null, 1, "INITIAL", "PRESENT",
                "NONE", "NOT_APPLIED", new BigDecimal("74.00"), "A", "A", true);
        attemptIds[1] = attempt(sessionId, originalIds[1], null, 1, "INITIAL", "PRESENT",
                "UNDER_INVESTIGATION", "NOT_APPLIED", new BigDecimal("92.00"), "A+", "A+", true);
        attemptIds[2] = attempt(sessionId, originalIds[2], null, 1, "INITIAL", "ABSENT",
                "NONE", "APPROVED", null, null, null, false);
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
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)", juniorId, seniorId,
                studentAccountA, studentAccountB);
    }

    @Test
    void previewsReadOnlyThenCorrectsPublishedResultVisibleImmediatelyToStudent() {
        Timestamp originalPublication = jdbc.queryForObject(
                "SELECT published_at FROM examination_attempts WHERE id = ?", Timestamp.class, attemptIds[0]);
        var preview = correction.preview(sessionId,
                new ExaminationMarksCorrectionPreviewRequest(numbers[0], new BigDecimal("63")),
                seniorName);
        assertEquals("A", preview.previousOfficialGrade());
        assertEquals("B+", preview.proposedOfficialGrade());
        assertEquals(new BigDecimal("74.00"), marks(attemptIds[0]));
        var result = correction.correct(sessionId, request(0, "63", "74"), seniorName);
        assertTrue(result.changed());
        assertEquals("B+", result.correctedOfficialGrade());
        assertEquals(List.of("B+", "B+", "PUBLISHED", "NONE"), jdbc.queryForObject("""
                SELECT calculated_grade, official_grade, publication_status, withheld_status
                FROM examination_attempts WHERE id = ?
                """, (rs, row) -> List.of(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getString(4)), attemptIds[0]));
        assertEquals(originalPublication, jdbc.queryForObject(
                "SELECT published_at FROM examination_attempts WHERE id = ?", Timestamp.class, attemptIds[0]));
        assertEquals(seniorId, jdbc.queryForObject(
                "SELECT published_by FROM examination_attempts WHERE id = ?", Long.class, attemptIds[0]));
        assertEquals(seniorId, jdbc.queryForObject(
                "SELECT updated_by FROM examination_attempts WHERE id = ?", Long.class, attemptIds[0]));
        assertNotNull(jdbc.queryForObject(
                "SELECT updated_at FROM examination_attempts WHERE id = ?", Timestamp.class, attemptIds[0]));
        assertEquals("B+", studentResult(studentNameA));
        assertEquals(new BigDecimal("92.00"), marks(attemptIds[1]));
        assertNull(marks(attemptIds[2]));
    }

    @Test
    void keepsUnpublishedAndActiveWhResultsHiddenAndNoOpPreservesTimestamp() {
        jdbc.update("""
                UPDATE examination_attempts SET publication_status = 'UNPUBLISHED',
                    published_by = NULL, published_at = NULL WHERE id = ?
                """, attemptIds[0]);
        Timestamp before = jdbc.queryForObject(
                "SELECT updated_at FROM examination_attempts WHERE id = ?", Timestamp.class, attemptIds[0]);
        assertFalse(correction.correct(sessionId, request(0, "74.00", "74"), seniorName).changed());
        assertEquals(before, jdbc.queryForObject(
                "SELECT updated_at FROM examination_attempts WHERE id = ?", Timestamp.class, attemptIds[0]));
        correction.correct(sessionId, request(0, "63", "74"), seniorName);
        assertEquals("Pending", studentResult(studentNameA));
        correction.correct(sessionId, request(1, "75", "92"), seniorName);
        assertEquals("UNDER_INVESTIGATION", jdbc.queryForObject(
                "SELECT withheld_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[1]));
        assertEquals("WH", studentResult(studentNameB));
        specialResults.recordWithheld(sessionId,
                new ExaminationWithheldDecisionRequest(numbers[1], "CLEARED"), seniorName);
        assertEquals("A", studentResult(studentNameB));
        assertEquals("PUBLISHED", jdbc.queryForObject(
                "SELECT publication_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[1]));
    }

    @Test
    void rejectsInvalidStaleAbsentAndMissingMarksWithoutChangingOtherAttempts() {
        assertEquals(HttpStatus.BAD_REQUEST,
                status(() -> correction.correct(sessionId, request(0, "84.50", "74"), seniorName)));
        assertEquals(HttpStatus.CONFLICT,
                status(() -> correction.correct(sessionId, request(0, "60", "73"), seniorName)));
        assertEquals(HttpStatus.CONFLICT,
                status(() -> correction.correct(sessionId, request(2, "60", "0"), seniorName)));
        jdbc.update("UPDATE examination_attempts SET marks = NULL WHERE id = ?", attemptIds[1]);
        assertEquals(HttpStatus.CONFLICT,
                status(() -> correction.correct(sessionId, request(1, "60", "92"), seniorName)));
        assertEquals(new BigDecimal("74.00"), marks(attemptIds[0]));
        assertEquals("A", jdbc.queryForObject(
                "SELECT official_grade FROM examination_attempts WHERE id = ?", String.class, attemptIds[0]));
    }

    @Test
    void correctsOrdinaryWhAndMedicalRepeatsWithApplicableCaps() {
        jdbc.update("UPDATE examination_attempts SET withheld_status = 'PENALTY_CONFIRMED' WHERE id = ?",
                attemptIds[1]);
        correction.correct(sessionId, request(1, "75", "92"), seniorName);
        assertEquals("WH", studentResult(studentNameB));
        long nextSession = session("2025/2026");
        long[] nextIds = new long[3];
        String[] types = {"ORDINARY_REPEAT", "WH_REPEAT", "MEDICAL_FOLLOW_UP"};
        String[] registrationTypes = {"REPEAT", "REPEAT", "MEDICAL"};
        for (int i = 0; i < 3; i++) {
            long registration = jdbc.queryForObject("""
                    INSERT INTO repeat_medical_registrations(student_module_registration_id,
                        examination_session_id, registration_type, registration_status, created_by)
                    VALUES (?, ?, ?, 'REGISTERED', ?) RETURNING id
                    """, Long.class, originalIds[i], nextSession, registrationTypes[i], juniorId);
            nextIds[i] = attempt(nextSession, originalIds[i], registration, 2, types[i],
                    "PRESENT", "NONE", "NOT_APPLIED", new BigDecimal("94.00"),
                    "A+", i < 2 ? "C" : "A+", false);
        }
        assertEquals("C", correction.correct(nextSession,
                new ExaminationMarksCorrectionRequest(numbers[0], new BigDecimal("78"),
                        new BigDecimal("94")), seniorName).correctedOfficialGrade());
        assertEquals("C", correction.correct(nextSession,
                new ExaminationMarksCorrectionRequest(numbers[1], new BigDecimal("78"),
                        new BigDecimal("94")), seniorName).correctedOfficialGrade());
        assertEquals("A", correction.correct(nextSession,
                new ExaminationMarksCorrectionRequest(numbers[2], new BigDecimal("78"),
                        new BigDecimal("94")), seniorName).correctedOfficialGrade());
        assertEquals(new BigDecimal("78.00"), marks(nextIds[1]));
        assertEquals("PENALTY_CONFIRMED", jdbc.queryForObject(
                "SELECT withheld_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[1]));
        assertEquals("APPROVED", jdbc.queryForObject(
                "SELECT medical_status FROM examination_attempts WHERE id = ?", String.class, attemptIds[2]));
    }

    @Test
    void rollsBackWhenPersistenceFails() {
        doThrow(new DataIntegrityViolationException("simulated persistence failure"))
                .when(attemptRepository).saveAndFlush(any(ExaminationAttempt.class));
        assertThrows(DataIntegrityViolationException.class,
                () -> correction.correct(sessionId, request(0, "63", "74"), seniorName));
        assertEquals(new BigDecimal("74.00"), marks(attemptIds[0]));
        assertEquals("A", jdbc.queryForObject(
                "SELECT official_grade FROM examination_attempts WHERE id = ?", String.class, attemptIds[0]));
    }

    @Test
    void serializesConcurrentCorrectionsAndRejectsStaleSecondRequest() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            Callable<Integer> task = () -> {
                start.await();
                try {
                    correction.correct(sessionId, request(0, "63", "74"), seniorName);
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
        }
        assertEquals(new BigDecimal("63.00"), marks(attemptIds[0]));
    }

    private ExaminationMarksCorrectionRequest request(int index, String marks, String old) {
        return new ExaminationMarksCorrectionRequest(numbers[index],
                new BigDecimal(marks), new BigDecimal(old));
    }

    private String studentResult(String username) {
        return studentResults.getOwnResults(username, 1, 2).years().getFirst()
                .semesters().getFirst().results().getFirst().result();
    }

    private BigDecimal marks(long id) {
        return jdbc.queryForObject("SELECT marks FROM examination_attempts WHERE id = ?",
                BigDecimal.class, id);
    }

    private long user(String name, String role) {
        return jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', ?, true, false) RETURNING id
                """, Long.class, name, role);
    }

    private long session(String year) {
        return jdbc.queryForObject("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester,
                    attendance_status, attendance_completed_by, attendance_completed_at, created_by)
                VALUES (?, ?, 2, 'COMPLETED', ?, CURRENT_TIMESTAMP, ?) RETURNING id
                """, Long.class, moduleId, year, juniorId, juniorId);
    }

    private long attempt(long session, long original, Long registration, int number, String type,
                         String attendance, String withheld, String medical, BigDecimal marks,
                         String calculated, String official, boolean published) {
        Long publishedById = null;
        if (published) {
            publishedById = seniorId;
        }
        return jdbc.queryForObject("""
                INSERT INTO examination_attempts(student_module_registration_id, examination_session_id,
                    repeat_medical_registration_id, attempt_number, attempt_type, attendance_status,
                    withheld_status, medical_status, marks, calculated_grade, official_grade,
                    publication_status, published_by, published_at, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                    CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE NULL END, ?) RETURNING id
                """, Long.class, original, session, registration, number, type, attendance,
                withheld, medical, marks, calculated, official,
                published ? "PUBLISHED" : "UNPUBLISHED", publishedById,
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
