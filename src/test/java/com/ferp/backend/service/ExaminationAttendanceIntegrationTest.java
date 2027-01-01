package com.ferp.backend.service;

import com.ferp.backend.dto.CreateExaminationSessionRequest;
import com.ferp.backend.dto.ExaminationAttendanceRequest;
import com.ferp.backend.dto.ExaminationAttendanceRequest.Entry;
import com.ferp.backend.dto.ExaminationCandidatesResponse.CandidateSource;
import com.ferp.backend.dto.RepeatMedicalRegistrationRequest;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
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
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
@ActiveProfiles("test")
class ExaminationAttendanceIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ExaminationAttendanceService attendance;
    @Autowired private RepeatMedicalRegistrationService repeatService;
    @MockitoSpyBean private ExaminationAttemptRepository attempts;

    private long staffId;
    private long programmeId;
    private long moduleId;
    private final long[] originalIds = new long[6];
    private final String[] numbers = new String[6];
    private String moduleCode;
    private String username;

    @BeforeEach
    void setUp() throws SQLException {
        assertTestDatabase();
        String token;
        String letters;
        String prefix;
        int phoneBase;
        do {
            token = UUID.randomUUID().toString().replace("-", "");
            StringBuilder code = new StringBuilder(4);
            for (int i = 0; i < 4; i++) code.append((char) ('A' + Character.digit(token.charAt(i), 16)));
            letters = code.toString();
            prefix = letters.substring(0, 2);
            phoneBase = Math.abs(token.hashCode() % 99999990);
        } while (jdbc.queryForObject("""
                SELECT COUNT(*) FROM degree_programmes
                WHERE programme_code = ? OR registration_prefix = ?
                """, Long.class, letters, prefix) != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM course_modules WHERE module_code = ?",
                Long.class, letters + " 12012") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE registration_number LIKE ?",
                Long.class, prefix + "/2021/%") != 0
                || jdbc.queryForObject("""
                    SELECT COUNT(*) FROM students WHERE phone_number BETWEEN ? AND ?
                    """, Long.class, "07" + String.format("%08d", phoneBase),
                    "07" + String.format("%08d", phoneBase + 5)) != 0);
        username = "attendance-test-" + token;
        moduleCode = letters + " 12012";
        staffId = jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', 'JUNIOR_STAFF', true, false) RETURNING id
                """, Long.class, username);
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Attendance test programme', 4, ?) RETURNING id
                """, Long.class, letters, prefix);
        moduleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Attendance test module', 1, 2, 2) RETURNING module_id
                """, Long.class, moduleCode);
        for (int i = 0; i < 6; i++) {
            numbers[i] = prefix + "/2021/" + String.format("%03d", i + 1);
            long studentId = jdbc.queryForObject("""
                    INSERT INTO students(registration_number, name_with_initials, full_name,
                        university_email, phone_number, degree_programme_id, intake_academic_year)
                    VALUES (?, 'A. Candidate', 'Attendance Candidate', ?, ?, ?, '2021/2022') RETURNING id
                    """, Long.class, numbers[i], token + i + "@stu.kln.ac.lk",
                    "07" + String.format("%08d", phoneBase + i), programmeId);
            long annualId = jdbc.queryForObject("""
                    INSERT INTO student_annual_registrations(student_id, academic_year, academic_level, created_by)
                    VALUES (?, ?, 1, ?) RETURNING id
                    """, Long.class, studentId, i < 3 ? "2024/2025" : "2023/2024", staffId);
            originalIds[i] = jdbc.queryForObject("""
                    INSERT INTO student_module_registrations(
                        annual_registration_id, module_id, registration_category, registration_status, created_by)
                    VALUES (?, ?, 'COMPULSORY', ?, ?) RETURNING id
                    """, Long.class, annualId, moduleId, i == 2 ? "DROPPED" : "ACTIVE", staffId);
        }
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (staffId == 0) return;
        assertTestDatabase();
        jdbc.update("""
                DELETE FROM examination_attempts WHERE examination_session_id IN
                    (SELECT id FROM examination_sessions WHERE module_id = ?)
                """, moduleId);
        jdbc.update("""
                DELETE FROM repeat_medical_registrations WHERE examination_session_id IN
                    (SELECT id FROM examination_sessions WHERE module_id = ?)
                """, moduleId);
        jdbc.update("DELETE FROM examination_sessions WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM student_module_registrations WHERE module_id = ?", moduleId);
        jdbc.update("""
                DELETE FROM student_annual_registrations WHERE student_id IN
                    (SELECT id FROM students WHERE degree_programme_id = ?)
                """, programmeId);
        jdbc.update("DELETE FROM students WHERE degree_programme_id = ?", programmeId);
        jdbc.update("DELETE FROM course_modules WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM degree_programmes WHERE id = ?", programmeId);
        jdbc.update("DELETE FROM users WHERE id = ?", staffId);
    }

    @Test
    void createsAndReusesSessionAndFindsOnlyActiveInitialCandidates() {
        long session = targetSession();
        assertEquals(session, targetSession());
        assertEquals(session, attendance.findSession(moduleCode, "2024/2025").id());
        var response = attendance.getCandidates(session);
        assertEquals(2, response.candidates().size());
        assertEquals(List.of(numbers[0], numbers[1]), response.candidates().stream()
                .map(candidate -> candidate.registrationNumber()).toList());
        assertTrue(response.candidates().stream().allMatch(candidate ->
                candidate.source() == CandidateSource.INITIAL
                        && candidate.attendanceStatus()
                            == com.ferp.backend.entity.ExaminationAttempt.AttendanceStatus.NOT_RECORDED));
        assertEquals("NOT_COMPLETED", jdbc.queryForObject(
                "SELECT attendance_status FROM examination_sessions WHERE id = ?", String.class, session));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_sessions
                WHERE module_id = ? AND examination_academic_year = '2024/2025'
                """, Integer.class, moduleId));
    }

    @Test
    void recordsBatchAndAllowsIdempotentCorrectionWithoutChangingResults() {
        long session = targetSession();
        attendance.recordAttendance(session, entries(
                new Entry(numbers[0], "PRESENT"), new Entry(numbers[1], "ABSENT")), username);
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?",
                Integer.class, session));
        assertEquals("INITIAL", jdbc.queryForObject("""
                SELECT attempt_type FROM examination_attempts
                WHERE examination_session_id = ? AND student_module_registration_id = ?
                """, String.class, session, originalIds[0]));
        assertEquals(1, jdbc.queryForObject("""
                SELECT attempt_number FROM examination_attempts
                WHERE examination_session_id = ? AND student_module_registration_id = ?
                """, Integer.class, session, originalIds[0]));
        jdbc.update("""
                UPDATE examination_attempts SET marks = 72.50, calculated_grade = 'B+',
                    official_grade = 'B+', medical_status = 'APPROVED',
                    withheld_status = 'UNDER_INVESTIGATION'
                WHERE examination_session_id = ? AND student_module_registration_id = ?
                """, session, originalIds[0]);
        attendance.recordAttendance(session, entries(new Entry(numbers[0], "ABSENT")), username);
        attendance.recordAttendance(session, entries(new Entry(numbers[0], "ABSENT")), username);
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?",
                Integer.class, session));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?
                    AND student_module_registration_id = ? AND attendance_status = 'ABSENT'
                    AND marks = 72.50 AND calculated_grade = 'B+' AND official_grade = 'B+'
                    AND medical_status = 'APPROVED' AND withheld_status = 'UNDER_INVESTIGATION'
                    AND publication_status = 'UNPUBLISHED' AND updated_by = ?
                """, Integer.class, session, originalIds[0], staffId));
    }

    @Test
    void findsAcceptedRepeatAndMedicalCandidatesButNotCancelledApplications() {
        long session = targetSession();
        insertRepeat(session, originalIds[3], "REPEAT", "REGISTERED");
        insertRepeat(session, originalIds[4], "MEDICAL", "REGISTERED");
        insertRepeat(session, originalIds[5], "REPEAT", "CANCELLED");
        var candidates = attendance.getCandidates(session).candidates();
        assertEquals(4, candidates.size());
        assertEquals(List.of(CandidateSource.INITIAL, CandidateSource.INITIAL,
                        CandidateSource.REPEAT, CandidateSource.MEDICAL),
                candidates.stream().map(candidate -> candidate.source()).toList());
        // Missing historical attempts do not hide the accepted candidate from the roster.
        ResponseStatusException missing = assertThrows(ResponseStatusException.class,
                () -> attendance.recordAttendance(session,
                        entries(new Entry(numbers[3], "PRESENT")), username));
        assertEquals(HttpStatus.CONFLICT, missing.getStatusCode());
        assertTrue(missing.getReason().contains(numbers[3]));
        assertTrue(missing.getReason().contains(moduleCode));
        long past = insertSession("2023/2024");
        insertInitialAttempt(past, originalIds[4], "NOT_APPLIED", "NONE");
        ResponseStatusException unapproved = assertThrows(ResponseStatusException.class,
                () -> attendance.recordAttendance(session,
                        entries(new Entry(numbers[4], "PRESENT")), username));
        assertEquals(HttpStatus.CONFLICT, unapproved.getStatusCode());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?",
                Integer.class, session));
    }

    @Test
    void numbersSubsequentAttemptsSequentiallyAcrossAcademicYearGaps() {
        long past = insertSession("2023/2024");
        insertInitialAttempt(past, originalIds[3], "NOT_APPLIED", "NONE");
        long later = attendance.createOrReuseSession(new CreateExaminationSessionRequest(
                moduleCode, "2026/2027"), username).id();
        insertRepeat(later, originalIds[3], "REPEAT", "REGISTERED");
        attendance.recordAttendance(later, entries(new Entry(numbers[3], "PRESENT")), username);
        assertEquals(2, jdbc.queryForObject("""
                SELECT attempt_number FROM examination_attempts
                WHERE examination_session_id = ? AND student_module_registration_id = ?
                """, Integer.class, later, originalIds[3]));
    }

    @Test
    void createsSequentialRepeatMedicalAndWithheldAttemptsFromActualHistory() {
        long session = targetSession();
        long past = insertSession("2023/2024");
        insertInitialAttempt(past, originalIds[3], "NOT_APPLIED", "NONE");
        insertInitialAttempt(past, originalIds[4], "APPROVED", "NONE");
        insertInitialAttempt(past, originalIds[5], "NOT_APPLIED", "PENALTY_CONFIRMED");
        long repeat = insertRepeat(session, originalIds[3], "REPEAT", "REGISTERED");
        long medical = insertRepeat(session, originalIds[4], "MEDICAL", "REGISTERED");
        long withheld = insertRepeat(session, originalIds[5], "REPEAT", "REGISTERED");
        attendance.recordAttendance(session, entries(new Entry(numbers[3], "PRESENT"),
                new Entry(numbers[4], "ABSENT"), new Entry(numbers[5], "PRESENT")), username);
        assertEquals(3, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_attempts
                WHERE examination_session_id = ? AND attempt_number = 2
                    AND repeat_medical_registration_id IN (?, ?, ?)
                    AND marks IS NULL AND calculated_grade IS NULL AND official_grade IS NULL
                    AND publication_status = 'UNPUBLISHED'
                """, Integer.class, session, repeat, medical, withheld));
        assertEquals("ORDINARY_REPEAT", attemptType(session, originalIds[3]));
        assertEquals("MEDICAL_FOLLOW_UP", attemptType(session, originalIds[4]));
        assertEquals("WH_REPEAT", attemptType(session, originalIds[5]));
    }

    @Test
    void invalidBatchRollsBackAllAttendanceAndRejectsDuplicateCandidates() {
        long session = targetSession();
        long repeat = insertRepeat(session, originalIds[3], "REPEAT", "REGISTERED");
        assertTrue(repeat > 0);
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> attendance.recordAttendance(session, entries(
                        new Entry(numbers[0], "PRESENT"), new Entry(numbers[3], "ABSENT")), username));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?",
                Integer.class, session));
        expect(HttpStatus.BAD_REQUEST, () -> attendance.recordAttendance(session,
                entries(new Entry(numbers[2], "PRESENT")), username));
        expect(HttpStatus.BAD_REQUEST, () -> attendance.recordAttendance(session,
                entries(new Entry(numbers[0], "PRESENT"), new Entry(numbers[0], "ABSENT")), username));
        insertRepeat(session, originalIds[0], "REPEAT", "REGISTERED");
        expect(HttpStatus.CONFLICT, () -> attendance.getCandidates(session));
    }

    @Test
    void repositoryFailureAfterFirstAttemptRollsBackTheWholeBatch() {
        long session = targetSession();
        doThrow(new DataIntegrityViolationException("simulated second attendance failure"))
                .when(attempts).saveAndFlush(argThat(attempt ->
                        originalIds[1] == attempt.getStudentModuleRegistration().getId()));
        assertThrows(DataIntegrityViolationException.class, () -> attendance.recordAttendance(session,
                entries(new Entry(numbers[0], "PRESENT"), new Entry(numbers[1], "ABSENT")), username));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM examination_attempts WHERE examination_session_id = ?",
                Integer.class, session));
    }

    @Test
    void completesOnlyFullyRecordedRosterAndBlocksLaterChangesAndRegistrations() {
        long session = targetSession();
        expect(HttpStatus.CONFLICT, () -> attendance.completeAttendance(session, username));
        attendance.recordAttendance(session, entries(new Entry(numbers[0], "PRESENT")), username);
        expect(HttpStatus.CONFLICT, () -> attendance.completeAttendance(session, username));
        attendance.recordAttendance(session, entries(new Entry(numbers[1], "ABSENT")), username);
        var completed = attendance.completeAttendance(session, username);
        assertEquals("COMPLETED", completed.attendanceStatus().name());
        assertEquals(username, completed.attendanceCompletedBy());
        assertNotNull(completed.attendanceCompletedAt());
        assertEquals(staffId, jdbc.queryForObject(
                "SELECT attendance_completed_by FROM examination_sessions WHERE id = ?", Long.class, session));
        expect(HttpStatus.CONFLICT, () -> attendance.recordAttendance(session,
                entries(new Entry(numbers[0], "ABSENT")), username));
        expect(HttpStatus.CONFLICT, () -> attendance.completeAttendance(session, username));
        expect(HttpStatus.CONFLICT, () -> repeatService.create(new RepeatMedicalRegistrationRequest(
                numbers[3], "2024/2025", BigDecimal.valueOf(2),
                List.of(new RepeatMedicalRegistrationRequest.ModuleSelection(moduleCode, "REPEAT"))),
                username));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM repeat_medical_registrations WHERE examination_session_id = ?",
                Integer.class, session));
    }

    @Test
    void rejectsEmptyRosterAndIneligibleStoredAttemptAtCompletion() {
        long emptySession = insertSession("2026/2027");
        expect(HttpStatus.CONFLICT, () -> attendance.completeAttendance(emptySession, username));
        long session = targetSession();
        attendance.recordAttendance(session, entries(new Entry(numbers[0], "PRESENT"),
                new Entry(numbers[1], "PRESENT")), username);
        insertInitialAttempt(session, originalIds[2], "NOT_APPLIED", "NONE");
        expect(HttpStatus.CONFLICT, () -> attendance.completeAttendance(session, username));
    }

    private long targetSession() {
        return attendance.createOrReuseSession(new CreateExaminationSessionRequest(moduleCode,
                "2024/2025"), username).id();
    }

    private ExaminationAttendanceRequest entries(Entry... entries) {
        return new ExaminationAttendanceRequest(List.of(entries));
    }

    private long insertSession(String year) {
        return jdbc.queryForObject("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester, created_by)
                VALUES (?, ?, 2, ?) RETURNING id
                """, Long.class, moduleId, year, staffId);
    }

    private long insertRepeat(long session, long original, String type, String status) {
        return jdbc.queryForObject("""
                INSERT INTO repeat_medical_registrations(student_module_registration_id,
                    examination_session_id, registration_type, registration_status, created_by)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, Long.class, original, session, type, status, staffId);
    }

    private void insertInitialAttempt(long session, long original, String medical, String withheld) {
        jdbc.update("""
                INSERT INTO examination_attempts(student_module_registration_id,
                    examination_session_id, attempt_number, attempt_type, attendance_status,
                    medical_status, withheld_status, created_by)
                VALUES (?, ?, 1, 'INITIAL', 'ABSENT', ?, ?, ?)
                """, original, session, medical, withheld, staffId);
    }

    private String attemptType(long session, long original) {
        return jdbc.queryForObject("""
                SELECT attempt_type FROM examination_attempts
                WHERE examination_session_id = ? AND student_module_registration_id = ?
                """, String.class, session, original);
    }

    private void expect(HttpStatus status, Executable operation) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class, operation);
        assertEquals(status, error.getStatusCode());
    }

    private void assertTestDatabase() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertEquals("ferp_test", connection.getCatalog(), "Tests must only use ferp_test");
        }
    }
}
