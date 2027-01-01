package com.ferp.backend.repository;

import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.entity.RepeatMedicalRegistration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class ExaminationPersistenceIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserRepository users;
    @Autowired private CourseModuleRepository modules;
    @Autowired private StudentModuleRegistrationRepository moduleRegistrations;
    @Autowired private ExaminationSessionRepository sessions;
    @Autowired private RepeatMedicalRegistrationRepository repeatRegistrations;
    @Autowired private ExaminationAttemptRepository attempts;

    private long userId;
    private long programmeId;
    private long studentId;
    private long moduleId;
    private long annualId;
    private long registrationId;

    @BeforeEach
    void setUp() throws SQLException {
        assertTestDatabase();
        String token;
        String code;
        String prefix;
        String phone;
        do {
            token = UUID.randomUUID().toString().replace("-", "");
            StringBuilder letters = new StringBuilder(4);
            for (int i = 0; i < 4; i++) {
                letters.append((char) ('A' + Character.digit(token.charAt(i), 16)));
            }
            code = letters.toString();
            prefix = code.substring(0, 2);
            phone = "07" + String.format("%08d", Math.abs(token.hashCode() % 100000000));
        } while (jdbc.queryForObject(
                "SELECT COUNT(*) FROM degree_programmes WHERE registration_prefix = ? OR programme_code = ?",
                Long.class, prefix, code) != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM course_modules WHERE module_code = ?",
                Long.class, code + " 11001") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE registration_number = ?",
                Long.class, prefix + "/2021/001") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE phone_number = ?",
                Long.class, phone) != 0);
        userId = jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role)
                VALUES (?, 'test-hash', 'JUNIOR_STAFF') RETURNING id
                """, Long.class, "examination-test-" + token);
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Examination test programme', 4, ?) RETURNING id
                """, Long.class, code, prefix);
        studentId = jdbc.queryForObject("""
                INSERT INTO students(registration_number, name_with_initials, full_name,
                    university_email, phone_number, degree_programme_id, intake_academic_year)
                VALUES (?, 'E. Student', 'Examination Student', ?, ?, ?, '2021/2022') RETURNING id
                """, Long.class, prefix + "/2021/001", token + "@stu.kln.ac.lk",
                phone, programmeId);
        moduleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Examination test module', 1, 1, 1) RETURNING module_id
                """, Long.class, code + " 11001");
        annualId = jdbc.queryForObject("""
                INSERT INTO student_annual_registrations(student_id, academic_year, academic_level, created_by)
                VALUES (?, '2025/2026', 1, ?) RETURNING id
                """, Long.class, studentId, userId);
        registrationId = jdbc.queryForObject("""
                INSERT INTO student_module_registrations(
                    annual_registration_id, module_id, registration_category, created_by)
                VALUES (?, ?, 'COMPULSORY', ?) RETURNING id
                """, Long.class, annualId, moduleId, userId);
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (userId == 0) return;
        assertTestDatabase();
        jdbc.update("DELETE FROM examination_attempts WHERE student_module_registration_id = ?", registrationId);
        jdbc.update("DELETE FROM repeat_medical_registrations WHERE student_module_registration_id = ?", registrationId);
        jdbc.update("DELETE FROM examination_sessions WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM student_module_registrations WHERE id = ?", registrationId);
        jdbc.update("DELETE FROM student_annual_registrations WHERE id = ?", annualId);
        jdbc.update("DELETE FROM course_modules WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM students WHERE id = ?", studentId);
        jdbc.update("DELETE FROM degree_programmes WHERE id = ?", programmeId);
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void flywayMigrationAppliedToPostgreSqlTestDatabase() {
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history
                WHERE version = '6' AND success
                """, Integer.class));
        for (String table : new String[]{
                "examination_sessions", "repeat_medical_registrations", "examination_attempts"}) {
            assertEquals(1, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.tables
                    WHERE table_schema = 'public' AND table_name = ?
                    """, Integer.class, table));
        }
    }

    @Test
    void repositoriesMapAllRelationshipsAndDefaults() {
        var staff = users.findById(userId).orElseThrow();
        var original = moduleRegistrations.findById(registrationId).orElseThrow();
        var session = new ExaminationSession();
        session.setModule(modules.findById(moduleId).orElseThrow());
        session.setExaminationAcademicYear("2025/2026");
        session.setSemester((short) 1);
        session.setCreatedBy(staff);
        session = sessions.saveAndFlush(session);
        assertNotNull(session.getCreatedAt());
        assertEquals(ExaminationSession.AttendanceStatus.NOT_COMPLETED, session.getAttendanceStatus());

        var initial = new ExaminationAttempt();
        initial.setStudentModuleRegistration(original);
        initial.setExaminationSession(session);
        initial.setAttemptNumber((short) 1);
        initial.setAttemptType(ExaminationAttempt.AttemptType.INITIAL);
        initial.setCreatedBy(staff);
        initial.setMarks(new BigDecimal("72.50"));
        initial.setCalculatedGrade("B+");
        initial.setOfficialGrade("B+");
        initial = attempts.saveAndFlush(initial);
        assertNotNull(initial.getCreatedAt());
        assertNotNull(initial.getUpdatedAt());
        assertNull(initial.getRepeatMedicalRegistration());
        assertEquals(ExaminationAttempt.AttendanceStatus.NOT_RECORDED, initial.getAttendanceStatus());
        assertEquals(ExaminationAttempt.MedicalStatus.NOT_APPLIED, initial.getMedicalStatus());
        assertEquals(ExaminationAttempt.WithheldStatus.NONE, initial.getWithheldStatus());
        assertEquals(ExaminationAttempt.PublicationStatus.UNPUBLISHED, initial.getPublicationStatus());
        assertEquals(new BigDecimal("72.50"), attempts.findById(initial.getId()).orElseThrow().getMarks());

        var nextSession = new ExaminationSession();
        nextSession.setModule(session.getModule());
        nextSession.setExaminationAcademicYear("2026/2027");
        nextSession.setSemester((short) 1);
        nextSession.setCreatedBy(staff);
        nextSession = sessions.saveAndFlush(nextSession);

        var repeat = new RepeatMedicalRegistration();
        repeat.setStudentModuleRegistration(original);
        repeat.setExaminationSession(nextSession);
        repeat.setRegistrationType(RepeatMedicalRegistration.RegistrationType.REPEAT);
        repeat.setCreatedBy(staff);
        repeat = repeatRegistrations.saveAndFlush(repeat);
        assertEquals(RepeatMedicalRegistration.RegistrationStatus.REGISTERED, repeat.getRegistrationStatus());
        assertNotNull(repeat.getCreatedAt());
        assertNotNull(repeat.getUpdatedAt());

        var subsequent = new ExaminationAttempt();
        subsequent.setStudentModuleRegistration(original);
        subsequent.setExaminationSession(nextSession);
        subsequent.setRepeatMedicalRegistration(repeat);
        subsequent.setAttemptNumber((short) 2);
        subsequent.setAttemptType(ExaminationAttempt.AttemptType.ORDINARY_REPEAT);
        subsequent.setCreatedBy(staff);
        subsequent = attempts.saveAndFlush(subsequent);

        assertEquals(session.getId(), sessions.findByModule_ModuleIdAndExaminationAcademicYear(
                moduleId, "2025/2026").orElseThrow().getId());
        assertEquals(nextSession.getId(), sessions.findByModule_ModuleIdOrderByExaminationAcademicYearDesc(
                moduleId).getFirst().getId());
        assertEquals(repeat.getId(), repeatRegistrations
                .findByExaminationSession_IdAndStudentModuleRegistration_Id(nextSession.getId(), registrationId)
                .orElseThrow().getId());
        assertEquals(1, repeatRegistrations.findByStudentModuleRegistration_IdOrderByIdAsc(registrationId).size());
        assertEquals(2, attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(registrationId).size());
        assertEquals(initial.getId(), attempts.findByStudentModuleRegistration_IdAndAttemptNumber(
                registrationId, (short) 1).orElseThrow().getId());
        assertEquals(subsequent.getId(), attempts.findByExaminationSession_IdAndStudentModuleRegistration_Id(
                nextSession.getId(), registrationId).orElseThrow().getId());
        assertEquals(subsequent.getId(), attempts.findByRepeatMedicalRegistration_Id(repeat.getId())
                .orElseThrow().getId());
        assertEquals(1, attempts.findByExaminationSession_IdOrderByIdAsc(session.getId()).size());
        assertEquals(moduleId, session.getModule().getModuleId());
        assertEquals(registrationId, repeat.getStudentModuleRegistration().getId());
        assertEquals(userId, subsequent.getCreatedBy().getId());
    }

    @Test
    void sessionYearSemesterAttendanceAndUniquenessConstraints() {
        long session = insertSession("2025/2026");
        assertEquals("NOT_COMPLETED", jdbc.queryForObject(
                "SELECT attendance_status FROM examination_sessions WHERE id = ?", String.class, session));
        assertThrows(DataIntegrityViolationException.class, () -> insertSession("2025/2026"));
        for (String year : new String[]{"2025-2026", "2025/2027", "9999/0000"}) {
            assertThrows(DataIntegrityViolationException.class, () -> insertSession(year));
        }
        for (int semester : new int[]{0, 3}) {
            assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                    "UPDATE examination_sessions SET semester = ? WHERE id = ?", semester, session));
        }
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_sessions SET attendance_status = 'INVALID' WHERE id = ?", session));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_sessions SET attendance_status = 'COMPLETED' WHERE id = ?", session));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_sessions SET attendance_completed_by = ? WHERE id = ?", userId, session));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_sessions SET attendance_completed_at = CURRENT_TIMESTAMP WHERE id = ?", session));
        jdbc.update("""
                UPDATE examination_sessions SET attendance_status = 'COMPLETED',
                    attendance_completed_by = ?, attendance_completed_at = CURRENT_TIMESTAMP WHERE id = ?
                """, userId, session);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_sessions SET attendance_completed_by = NULL WHERE id = ?", session));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_sessions SET attendance_completed_at = NULL WHERE id = ?", session));
    }

    @Test
    void repeatRegistrationConstraintsAndDefaults() {
        long session = insertSession("2026/2027");
        long repeat = insertRepeat(session, "MEDICAL");
        assertEquals("REGISTERED", jdbc.queryForObject(
                "SELECT registration_status FROM repeat_medical_registrations WHERE id = ?", String.class, repeat));
        assertThrows(DataIntegrityViolationException.class, () -> insertRepeat(session, "REPEAT"));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE repeat_medical_registrations SET registration_type = 'INVALID' WHERE id = ?", repeat));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE repeat_medical_registrations SET registration_status = 'PENDING' WHERE id = ?", repeat));
        jdbc.update("UPDATE repeat_medical_registrations SET registration_status = 'CANCELLED' WHERE id = ?", repeat);
        assertEquals("CANCELLED", jdbc.queryForObject(
                "SELECT registration_status FROM repeat_medical_registrations WHERE id = ?", String.class, repeat));
    }

    @Test
    void attemptsAcrossYearsAndReferenceConstraints() {
        long firstSession = insertSession("2025/2026");
        long secondSession = insertSession("2026/2027");
        long thirdSession = insertSession("2027/2028");
        long fourthSession = insertSession("2028/2029");
        long fifthSession = insertSession("2029/2030");
        long initial = insertAttempt(firstSession, null, 1, "INITIAL");
        long repeat = insertRepeat(secondSession, "REPEAT");
        long second = insertAttempt(secondSession, repeat, 2, "ORDINARY_REPEAT");
        long medical = insertRepeat(thirdSession, "MEDICAL");
        insertAttempt(thirdSession, medical, 3, "MEDICAL_FOLLOW_UP");
        long fourthRepeat = insertRepeat(fourthSession, "REPEAT");
        long fourth = insertAttempt(fourthSession, fourthRepeat, 4, "WH_REPEAT");
        assertEquals(4, attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(registrationId).size());
        long duplicateSessionApplication = insertRepeat(firstSession, "REPEAT");
        long duplicateNumberApplication = insertRepeat(fifthSession, "REPEAT");
        assertThrows(DataIntegrityViolationException.class,
                () -> insertAttempt(firstSession, duplicateSessionApplication, 5, "WH_REPEAT"));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertAttempt(fifthSession, duplicateNumberApplication, 2, "WH_REPEAT"));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET repeat_medical_registration_id = ? WHERE id = ?", repeat, initial));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET repeat_medical_registration_id = ? WHERE id = ?", medical, second));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET repeat_medical_registration_id = ? WHERE id = ?", repeat, fourth));
    }

    @Test
    void attemptTypeNumberAndNullableReferenceConstraints() {
        long firstSession = insertSession("2025/2026");
        long nextSession = insertSession("2026/2027");
        long repeat = insertRepeat(nextSession, "REPEAT");
        for (int number : new int[]{0, 2}) {
            assertThrows(DataIntegrityViolationException.class,
                    () -> insertAttempt(firstSession, null, number, "INITIAL"));
        }
        assertThrows(DataIntegrityViolationException.class,
                () -> insertAttempt(firstSession, repeat, 1, "INITIAL"));
        for (String type : new String[]{"ORDINARY_REPEAT", "MEDICAL_FOLLOW_UP", "WH_REPEAT"}) {
            assertThrows(DataIntegrityViolationException.class,
                    () -> insertAttempt(firstSession, null, 2, type));
            assertThrows(DataIntegrityViolationException.class,
                    () -> insertAttempt(nextSession, repeat, 1, type));
        }
        assertThrows(DataIntegrityViolationException.class,
                () -> insertAttempt(firstSession, null, 1, "INVALID"));
        insertAttempt(firstSession, null, 1, "INITIAL");
        insertAttempt(nextSession, repeat, 2, "WH_REPEAT");
    }

    @Test
    void attemptStatusesMarksAndGradesAreChecked() {
        long session = insertSession("2025/2026");
        long attempt = insertAttempt(session, null, 1, "INITIAL");
        assertEquals("NOT_RECORDED", jdbc.queryForObject(
                "SELECT attendance_status FROM examination_attempts WHERE id = ?", String.class, attempt));
        assertEquals("NOT_APPLIED", jdbc.queryForObject(
                "SELECT medical_status FROM examination_attempts WHERE id = ?", String.class, attempt));
        assertEquals("NONE", jdbc.queryForObject(
                "SELECT withheld_status FROM examination_attempts WHERE id = ?", String.class, attempt));
        assertEquals("UNPUBLISHED", jdbc.queryForObject(
                "SELECT publication_status FROM examination_attempts WHERE id = ?", String.class, attempt));
        for (String column : new String[]{
                "attendance_status", "medical_status", "withheld_status", "publication_status"}) {
            assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                    "UPDATE examination_attempts SET " + column + " = 'INVALID' WHERE id = ?", attempt));
        }
        for (String status : new String[]{"PRESENT", "ABSENT", "NOT_RECORDED"}) {
            jdbc.update("UPDATE examination_attempts SET attendance_status = ? WHERE id = ?", status, attempt);
        }
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET medical_status = 'PENDING' WHERE id = ?", attempt));
        for (String status : new String[]{"APPROVED", "REJECTED", "NOT_APPLIED"}) {
            jdbc.update("UPDATE examination_attempts SET medical_status = ? WHERE id = ?", status, attempt);
        }
        for (String status : new String[]{"UNDER_INVESTIGATION", "CLEARED", "PENALTY_CONFIRMED", "NONE"}) {
            jdbc.update("UPDATE examination_attempts SET withheld_status = ? WHERE id = ?", status, attempt);
        }
        for (String marks : new String[]{"-0.01", "100.01"}) {
            assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                    "UPDATE examination_attempts SET marks = ? WHERE id = ?", new BigDecimal(marks), attempt));
        }
        for (String column : new String[]{"calculated_grade", "official_grade"}) {
            assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                    "UPDATE examination_attempts SET " + column + " = 'F' WHERE id = ?", attempt));
            for (String grade : new String[]{"A+", "A", "A-", "B+", "B", "B-",
                    "C+", "C", "C-", "D+", "D", "E"}) {
                jdbc.update("UPDATE examination_attempts SET " + column + " = ? WHERE id = ?", grade, attempt);
            }
        }
        jdbc.update("UPDATE examination_attempts SET marks = 0, calculated_grade = NULL WHERE id = ?", attempt);
        jdbc.update("UPDATE examination_attempts SET marks = 100, official_grade = NULL WHERE id = ?", attempt);
    }

    @Test
    void publicationMetadataMustMatchStatus() {
        long attempt = insertAttempt(insertSession("2025/2026"), null, 1, "INITIAL");
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET publication_status = 'PUBLISHED' WHERE id = ?", attempt));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET published_by = ? WHERE id = ?", userId, attempt));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET published_at = CURRENT_TIMESTAMP WHERE id = ?", attempt));
        jdbc.update("""
                UPDATE examination_attempts SET publication_status = 'PUBLISHED',
                    published_by = ?, published_at = CURRENT_TIMESTAMP WHERE id = ?
                """, userId, attempt);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET published_by = NULL WHERE id = ?", attempt));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET published_at = NULL WHERE id = ?", attempt));
        jdbc.update("""
                UPDATE examination_attempts SET publication_status = 'UNPUBLISHED',
                    published_by = NULL, published_at = NULL WHERE id = ?
                """, attempt);
    }

    @Test
    void foreignKeysRejectMissingParentsAndPreventCascadingDeletion() {
        long absent = Long.MAX_VALUE;
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester, created_by)
                VALUES (?, '2025/2026', 1, ?)
                """, absent, userId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester, created_by)
                VALUES (?, '2025/2026', 1, ?)
                """, moduleId, absent));
        long session = insertSession("2025/2026");
        long repeatSession = insertSession("2026/2027");
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO repeat_medical_registrations(
                    student_module_registration_id, examination_session_id, registration_type, created_by)
                VALUES (?, ?, 'REPEAT', ?)
                """, absent, session, userId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO repeat_medical_registrations(
                    student_module_registration_id, examination_session_id, registration_type, created_by)
                VALUES (?, ?, 'REPEAT', ?)
                """, registrationId, absent, userId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO repeat_medical_registrations(
                    student_module_registration_id, examination_session_id, registration_type, created_by)
                VALUES (?, ?, 'REPEAT', ?)
                """, registrationId, session, absent));
        long repeat = insertRepeat(repeatSession, "REPEAT");
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO examination_attempts(
                    student_module_registration_id, examination_session_id, attempt_number, attempt_type, created_by)
                VALUES (?, ?, 1, 'INITIAL', ?)
                """, absent, session, userId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO examination_attempts(
                    student_module_registration_id, examination_session_id, attempt_number, attempt_type, created_by)
                VALUES (?, ?, 1, 'INITIAL', ?)
                """, registrationId, absent, userId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO examination_attempts(
                    student_module_registration_id, examination_session_id, attempt_number, attempt_type, created_by)
                VALUES (?, ?, 1, 'INITIAL', ?)
                """, registrationId, session, absent));
        long attempt = insertAttempt(session, null, 1, "INITIAL");
        insertAttempt(repeatSession, repeat, 2, "ORDINARY_REPEAT");
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET created_by = ? WHERE id = ?", absent, attempt));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET updated_by = ? WHERE id = ?", absent, attempt));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE examination_attempts SET repeat_medical_registration_id = ? WHERE id = ?", absent, attempt));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE repeat_medical_registrations SET updated_by = ? WHERE id = ?", absent, repeat));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "DELETE FROM student_module_registrations WHERE id = ?", registrationId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "DELETE FROM examination_sessions WHERE id = ?", session));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "DELETE FROM repeat_medical_registrations WHERE id = ?", repeat));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "DELETE FROM course_modules WHERE module_id = ?", moduleId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "DELETE FROM users WHERE id = ?", userId));
    }

    private long insertSession(String year) {
        return jdbc.queryForObject("""
                INSERT INTO examination_sessions(module_id, examination_academic_year, semester, created_by)
                VALUES (?, ?, 1, ?) RETURNING id
                """, Long.class, moduleId, year, userId);
    }

    private long insertRepeat(long session, String type) {
        return jdbc.queryForObject("""
                INSERT INTO repeat_medical_registrations(
                    student_module_registration_id, examination_session_id, registration_type, created_by)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, registrationId, session, type, userId);
    }

    private long insertAttempt(long session, Long repeat, int number, String type) {
        return jdbc.queryForObject("""
                INSERT INTO examination_attempts(
                    student_module_registration_id, examination_session_id,
                    repeat_medical_registration_id, attempt_number, attempt_type, created_by)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, registrationId, session, repeat, number, type, userId);
    }

    private void assertTestDatabase() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertEquals("ferp_test", connection.getCatalog(), "Tests must only use ferp_test");
        }
    }
}
