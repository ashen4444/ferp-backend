package com.ferp.backend.service;

import com.ferp.backend.dto.RepeatMedicalRegistrationRequest;
import com.ferp.backend.dto.RepeatMedicalRegistrationRequest.ModuleSelection;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.RepeatMedicalRegistration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class RepeatMedicalRegistrationIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RepeatMedicalRegistrationService service;

    private long staffId;
    private long seniorId;
    private long programmeId;
    private long studentId;
    private long firstModuleId;
    private long secondModuleId;
    private long unregisteredModuleId;
    private long semesterOneModuleId;
    private long originalFirstId;
    private long originalSecondId;
    private String registrationNumber;
    private String staffUsername;
    private String seniorUsername;
    private String firstCode;
    private String secondCode;
    private String unregisteredCode;
    private String semesterOneCode;

    @BeforeEach
    void setUp() throws SQLException {
        assertTestDatabase();
        String token;
        String letters;
        String prefix;
        String phone;
        do {
            token = UUID.randomUUID().toString().replace("-", "");
            StringBuilder code = new StringBuilder(4);
            for (int i = 0; i < 4; i++) {
                code.append((char) ('A' + Character.digit(token.charAt(i), 16)));
            }
            letters = code.toString();
            prefix = letters.substring(0, 2);
            phone = "07" + String.format("%08d", Math.abs(token.hashCode() % 100000000));
        } while (jdbc.queryForObject("""
                SELECT COUNT(*) FROM degree_programmes
                WHERE programme_code = ? OR registration_prefix = ?
                """, Long.class, letters, prefix) != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE registration_number = ? OR phone_number = ?",
                Long.class, prefix + "/2021/001", phone) != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM course_modules WHERE module_code IN (?, ?, ?, ?)",
                Long.class, letters + " 12012", letters + " 12023", letters + " 12034",
                letters + " 11001") != 0);
        registrationNumber = prefix + "/2021/001";
        staffUsername = "repeat-medical-test-" + token;
        seniorUsername = "repeat-medical-senior-" + token;
        firstCode = letters + " 12012";
        secondCode = letters + " 12023";
        unregisteredCode = letters + " 12034";
        semesterOneCode = letters + " 11001";

        staffId = jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', 'JUNIOR_STAFF', true, false) RETURNING id
                """, Long.class, staffUsername);
        seniorId = jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', 'SENIOR_STAFF', true, false) RETURNING id
                """, Long.class, seniorUsername);
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Repeat medical test programme', 4, ?) RETURNING id
                """, Long.class, letters, prefix);
        studentId = jdbc.queryForObject("""
                INSERT INTO students(registration_number, name_with_initials, full_name,
                    university_email, phone_number, degree_programme_id, intake_academic_year)
                VALUES (?, 'R. Student', 'Repeat Medical Student', ?, ?, ?, '2021/2022') RETURNING id
                """, Long.class, registrationNumber, token + "@stu.kln.ac.lk", phone, programmeId);
        firstModuleId = insertModule(firstCode, (short) 2, (short) 2);
        secondModuleId = insertModule(secondCode, (short) 2, (short) 3);
        unregisteredModuleId = insertModule(unregisteredCode, (short) 2, (short) 4);
        semesterOneModuleId = insertModule(semesterOneCode, (short) 1, (short) 1);
        long annualId = insertAnnual("2023/2024");
        originalFirstId = insertOriginal(annualId, firstModuleId, "ACTIVE");
        originalSecondId = insertOriginal(annualId, secondModuleId, "ACTIVE");
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (staffId == 0) return;
        assertTestDatabase();
        jdbc.update("""
                DELETE FROM examination_attempts WHERE student_module_registration_id IN
                    (SELECT r.id FROM student_module_registrations r
                     JOIN student_annual_registrations a ON a.id = r.annual_registration_id
                     WHERE a.student_id = ?)
                """, studentId);
        jdbc.update("""
                DELETE FROM repeat_medical_registrations WHERE student_module_registration_id IN
                    (SELECT r.id FROM student_module_registrations r
                     JOIN student_annual_registrations a ON a.id = r.annual_registration_id
                     WHERE a.student_id = ?)
                """, studentId);
        jdbc.update("DELETE FROM examination_sessions WHERE module_id IN (?, ?, ?, ?)",
                firstModuleId, secondModuleId, unregisteredModuleId, semesterOneModuleId);
        jdbc.update("""
                DELETE FROM student_module_registrations WHERE annual_registration_id IN
                    (SELECT id FROM student_annual_registrations WHERE student_id = ?)
                """, studentId);
        jdbc.update("DELETE FROM student_annual_registrations WHERE student_id = ?", studentId);
        jdbc.update("DELETE FROM course_modules WHERE module_id IN (?, ?, ?, ?)",
                firstModuleId, secondModuleId, unregisteredModuleId, semesterOneModuleId);
        jdbc.update("DELETE FROM students WHERE id = ?", studentId);
        jdbc.update("DELETE FROM degree_programmes WHERE id = ?", programmeId);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", staffId, seniorId);
    }

    @Test
    void createsRepeatAndMedicalTogetherReusingSessionAndAttributingStaff() {
        long existingSession = insertSession(firstModuleId, "2025/2026", (short) 2);
        var created = service.create(request("2025/2026",
                new ModuleSelection(firstCode, "REPEAT"),
                new ModuleSelection(secondCode, "MEDICAL")), staffUsername);
        assertEquals(2, created.size());
        assertEquals(List.of(RepeatMedicalRegistration.RegistrationType.REPEAT,
                        RepeatMedicalRegistration.RegistrationType.MEDICAL),
                created.stream().map(r -> r.registrationType()).toList());
        assertTrue(created.stream().allMatch(r -> r.registrationNumber().equals(registrationNumber)
                && r.fullName().equals("Repeat Medical Student")
                && r.createdBy().equals(staffUsername)
                && r.createdAt() != null
                && r.registrationStatus() == RepeatMedicalRegistration.RegistrationStatus.REGISTERED));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM repeat_medical_registrations WHERE created_by = ?",
                Integer.class, staffId));
        assertEquals(2, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_sessions
                WHERE module_id IN (?, ?) AND examination_academic_year = '2025/2026'
                """, Integer.class, firstModuleId, secondModuleId));
        assertEquals(existingSession, jdbc.queryForObject("""
                SELECT examination_session_id FROM repeat_medical_registrations
                WHERE student_module_registration_id = ?
                """, Long.class, originalFirstId));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_sessions
                WHERE module_id = ? AND attendance_status = 'NOT_COMPLETED'
                    AND attendance_completed_by IS NULL AND attendance_completed_at IS NULL
                """, Integer.class, secondModuleId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM examination_attempts WHERE created_by = ?",
                Integer.class, staffId));
        assertEquals(2, service.getByRegistrationNumber(registrationNumber).size());
    }

    @Test
    void rejectsInvalidRequestValuesBeforeWriting() {
        expect(HttpStatus.BAD_REQUEST, () -> service.create(request("2025/2027",
                new ModuleSelection(firstCode, "REPEAT")), staffUsername));
        expect(HttpStatus.BAD_REQUEST, () -> service.create(new RepeatMedicalRegistrationRequest(
                registrationNumber, "2025/2026", new BigDecimal("1.5"),
                List.of(new ModuleSelection(firstCode, "REPEAT"))), staffUsername));
        expect(HttpStatus.BAD_REQUEST, () -> service.create(new RepeatMedicalRegistrationRequest(
                registrationNumber, "2025/2026", BigDecimal.valueOf(3),
                List.of(new ModuleSelection(firstCode, "REPEAT"))), staffUsername));
        expect(HttpStatus.BAD_REQUEST, () -> service.create(new RepeatMedicalRegistrationRequest(
                registrationNumber, "2025/2026", BigDecimal.valueOf(2), List.of()), staffUsername));
        expect(HttpStatus.BAD_REQUEST, () -> service.create(request("2025/2026",
                new ModuleSelection(firstCode, "REPEAT"),
                new ModuleSelection(firstCode, "MEDICAL")), staffUsername));
        expect(HttpStatus.BAD_REQUEST, () -> service.create(request("2025/2026",
                new ModuleSelection(firstCode, "INVALID")), staffUsername));
        expect(HttpStatus.BAD_REQUEST, () -> service.create(request("2025/2026",
                new ModuleSelection(firstCode, null)), staffUsername));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM examination_sessions WHERE created_by = ?",
                Integer.class, staffId));
    }

    @Test
    void rejectsMissingStudentModuleAndOriginalAndSemesterMismatch() {
        expect(HttpStatus.NOT_FOUND, () -> service.create(new RepeatMedicalRegistrationRequest(
                registrationNumber.substring(0, 8) + "299", "2025/2026", BigDecimal.valueOf(2),
                List.of(new ModuleSelection(firstCode, "REPEAT"))), staffUsername));
        expect(HttpStatus.NOT_FOUND, () -> service.create(request("2025/2026",
                new ModuleSelection(firstCode.substring(0, 4) + " 12045", "REPEAT")), staffUsername));
        expect(HttpStatus.BAD_REQUEST, () -> service.create(request("2025/2026",
                new ModuleSelection(unregisteredCode, "REPEAT")), staffUsername));
        expect(HttpStatus.BAD_REQUEST, () -> service.create(request("2025/2026",
                new ModuleSelection(semesterOneCode, "REPEAT")), staffUsername));
        expect(HttpStatus.FORBIDDEN, () -> service.create(request("2025/2026",
                new ModuleSelection(firstCode, "REPEAT")), seniorUsername));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM repeat_medical_registrations WHERE created_by = ?",
                Integer.class, staffId));
    }

    @Test
    void rejectsAmbiguousActiveOriginalAndDroppedOriginal() {
        long secondAnnual = insertAnnual("2024/2025");
        insertOriginal(secondAnnual, firstModuleId, "ACTIVE");
        expect(HttpStatus.CONFLICT, () -> service.create(request("2025/2026",
                new ModuleSelection(firstCode, "REPEAT")), staffUsername));
        jdbc.update("UPDATE student_module_registrations SET registration_status = 'DROPPED' WHERE id = ?",
                originalFirstId);
        service.create(request("2025/2026", new ModuleSelection(firstCode, "REPEAT")), staffUsername);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM repeat_medical_registrations WHERE created_by = ?",
                Integer.class, staffId));
        expect(HttpStatus.BAD_REQUEST, () -> service.create(request("2025/2026",
                new ModuleSelection(unregisteredCode, "REPEAT")), staffUsername));
    }

    @Test
    void duplicateRegistrationAndMismatchedExistingSessionAreRejected() {
        service.create(request("2025/2026", new ModuleSelection(firstCode, "REPEAT")), staffUsername);
        expect(HttpStatus.CONFLICT, () -> service.create(request("2025/2026",
                new ModuleSelection(firstCode, "MEDICAL")), staffUsername));
        insertSession(secondModuleId, "2025/2026", (short) 1);
        expect(HttpStatus.CONFLICT, () -> service.create(request("2025/2026",
                new ModuleSelection(secondCode, "MEDICAL")), staffUsername));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM repeat_medical_registrations WHERE created_by = ?",
                Integer.class, staffId));
    }

    @Test
    void laterDuplicateRollsBackEarlierSessionAndRegistration() {
        long existingSession = insertSession(secondModuleId, "2025/2026", (short) 2);
        insertRepeat(existingSession, originalSecondId, "REPEAT");
        expect(HttpStatus.CONFLICT, () -> service.create(request("2025/2026",
                new ModuleSelection(firstCode, "REPEAT"),
                new ModuleSelection(secondCode, "MEDICAL")), staffUsername));
        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM examination_sessions
                WHERE module_id = ? AND examination_academic_year = '2025/2026'
                """, Integer.class, firstModuleId));
        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM repeat_medical_registrations
                WHERE student_module_registration_id = ?
                """, Integer.class, originalFirstId));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM repeat_medical_registrations WHERE created_by = ?",
                Integer.class, staffId));
    }

    @Test
    void returnsPreviousAttemptsForStaffReferenceAcrossOriginalRegistrations() {
        long firstSession = insertSession(firstModuleId, "2023/2024", (short) 2);
        jdbc.update("""
                INSERT INTO examination_attempts(student_module_registration_id, examination_session_id,
                    attempt_number, attempt_type, attendance_status, marks, calculated_grade, official_grade,
                    created_by)
                VALUES (?, ?, 1, 'INITIAL', 'PRESENT', 72.50, 'B+', 'B+', ?)
                """, originalFirstId, firstSession, staffId);
        long annual = insertAnnual("2024/2025");
        long secondOriginal = insertOriginal(annual, firstModuleId, "ACTIVE");
        long secondSession = insertSession(firstModuleId, "2025/2026", (short) 2);
        long repeat = insertRepeat(secondSession, secondOriginal, "REPEAT");
        jdbc.update("""
                INSERT INTO examination_attempts(student_module_registration_id, examination_session_id,
                    repeat_medical_registration_id, attempt_number, attempt_type, attendance_status, created_by)
                VALUES (?, ?, ?, 2, 'ORDINARY_REPEAT', 'ABSENT', ?)
                """, secondOriginal, secondSession, repeat, staffId);
        var previous = service.getPreviousAttempts(registrationNumber, firstCode);
        assertEquals(2, previous.size());
        assertEquals("2023/2024", previous.getFirst().examinationAcademicYear());
        assertEquals(new BigDecimal("72.50"), previous.getFirst().marks());
        assertEquals("B+", previous.getFirst().officialGrade());
        assertEquals(ExaminationAttempt.AttemptType.ORDINARY_REPEAT, previous.getLast().attemptType());
        assertEquals(ExaminationAttempt.AttendanceStatus.ABSENT, previous.getLast().attendanceStatus());
        assertTrue(service.getPreviousAttempts(registrationNumber, unregisteredCode).isEmpty());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM examination_attempts WHERE created_by = ?",
                Integer.class, staffId));
    }

    private RepeatMedicalRegistrationRequest request(String year, ModuleSelection... selections) {
        return new RepeatMedicalRegistrationRequest(registrationNumber, year, BigDecimal.valueOf(2),
                List.of(selections));
    }

    private void expect(HttpStatus expected, Executable executable) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class, executable);
        assertEquals(expected, error.getStatusCode());
    }

    private long insertModule(String code, short semester, short credits) {
        return jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Repeat medical test module', 1, ?, ?) RETURNING module_id
                """, Long.class, code, semester, credits);
    }

    private long insertAnnual(String year) {
        return jdbc.queryForObject("""
                INSERT INTO student_annual_registrations(student_id, academic_year, academic_level, created_by)
                VALUES (?, ?, 1, ?) RETURNING id
                """, Long.class, studentId, year, staffId);
    }

    private long insertOriginal(long annual, long module, String status) {
        return jdbc.queryForObject("""
                INSERT INTO student_module_registrations(
                    annual_registration_id, module_id, registration_category, registration_status, created_by)
                VALUES (?, ?, 'COMPULSORY', ?, ?) RETURNING id
                """, Long.class, annual, module, status, staffId);
    }

    private long insertSession(long module, String year, short semester) {
        return jdbc.queryForObject("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester, created_by)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, module, year, semester, staffId);
    }

    private long insertRepeat(long session, long original, String type) {
        return jdbc.queryForObject("""
                INSERT INTO repeat_medical_registrations(
                    student_module_registration_id, examination_session_id, registration_type, created_by)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, original, session, type, staffId);
    }

    private void assertTestDatabase() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertEquals("ferp_test", connection.getCatalog(), "Tests must only use ferp_test");
        }
    }
}
