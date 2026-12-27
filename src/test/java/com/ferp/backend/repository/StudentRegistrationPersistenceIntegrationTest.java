package com.ferp.backend.repository;

import com.ferp.backend.entity.StudentAnnualRegistration;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.StudentModuleRegistration.RegistrationCategory;
import com.ferp.backend.entity.StudentModuleRegistration.RegistrationStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class StudentRegistrationPersistenceIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StudentRepository students;
    @Autowired private CourseModuleRepository modules;
    @Autowired private UserRepository users;
    @Autowired private StudentAnnualRegistrationRepository annualRegistrations;
    @Autowired private StudentModuleRegistrationRepository moduleRegistrations;

    private long userId;
    private long programmeId;
    private long studentId;
    private long moduleId;
    private long annualId;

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
        } while (jdbc.queryForObject(
                "SELECT COUNT(*) FROM degree_programmes WHERE registration_prefix = ? OR programme_code = ?",
                Long.class, prefix, letters) != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM course_modules WHERE module_code = ?",
                Long.class, letters + " 11001") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE registration_number = ?",
                Long.class, prefix + "/2021/001") != 0
                || jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE phone_number = ?",
                Long.class, phone) != 0);
        userId = jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role)
                VALUES (?, 'test-hash', 'JUNIOR_STAFF') RETURNING id
                """, Long.class, "registration-test-" + token);
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Registration test programme', 4, ?) RETURNING id
                """, Long.class, letters, prefix);
        studentId = jdbc.queryForObject("""
                INSERT INTO students(registration_number, name_with_initials, full_name,
                    university_email, phone_number, degree_programme_id, intake_academic_year)
                VALUES (?, 'T. Student', 'Test Student', ?, ?, ?, '2021/2022') RETURNING id
                """, Long.class, prefix + "/2021/001", token + "@stu.kln.ac.lk",
                phone, programmeId);
        moduleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Registration test module', 1, 1, 1) RETURNING module_id
                """, Long.class, letters + " 11001");
        annualId = insertAnnual(studentId, "2025/2026", (short) 1, userId);
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (userId == 0) return;
        assertTestDatabase();
        jdbc.update("DELETE FROM student_module_registrations WHERE annual_registration_id = ?", annualId);
        jdbc.update("DELETE FROM student_annual_registrations WHERE id = ?", annualId);
        jdbc.update("DELETE FROM course_modules WHERE module_id = ?", moduleId);
        jdbc.update("DELETE FROM students WHERE id = ?", studentId);
        jdbc.update("DELETE FROM degree_programmes WHERE id = ?", programmeId);
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void repositoriesMapBothTablesAndPreserveDroppedRegistration() {
        assertEquals(studentId, students.findById(studentId).orElseThrow().getId());
        assertEquals(moduleId, modules.findById(moduleId).orElseThrow().getModuleId());
        assertTrue(users.findById(userId).isPresent());

        StudentAnnualRegistration annual = annualRegistrations.findById(annualId).orElseThrow();
        assertEquals(studentId, annual.getStudent().getId());
        assertEquals(userId, annual.getCreatedBy().getId());
        assertEquals("2025/2026", annual.getAcademicYear());
        assertEquals((short) 1, annual.getAcademicLevel());
        assertNotNull(annual.getCreatedAt());
        assertNotNull(annual.getUpdatedAt());

        StudentModuleRegistration registration = new StudentModuleRegistration();
        registration.setAnnualRegistration(annual);
        registration.setModule(modules.findById(moduleId).orElseThrow());
        registration.setCreatedBy(users.findById(userId).orElseThrow());
        registration.setRegistrationCategory(RegistrationCategory.COMPULSORY);
        registration = moduleRegistrations.saveAndFlush(registration);
        assertNotNull(registration.getCreatedAt());
        assertNotNull(registration.getUpdatedAt());
        assertEquals(RegistrationStatus.ACTIVE, registration.getRegistrationStatus());

        registration.setRegistrationStatus(RegistrationStatus.DROPPED);
        moduleRegistrations.saveAndFlush(registration);
        StudentModuleRegistration reloaded = moduleRegistrations.findById(registration.getId()).orElseThrow();
        assertEquals(RegistrationStatus.DROPPED, reloaded.getRegistrationStatus());
        assertEquals(moduleId, reloaded.getModule().getModuleId());
        assertEquals(userId, reloaded.getCreatedBy().getId());
    }

    @Test
    void annualConstraintsRejectDuplicatesInvalidYearsAndLevels() {
        assertThrows(DataIntegrityViolationException.class,
                () -> insertAnnual(studentId, "2025/2026", (short) 2, userId));
        for (String year : new String[]{"2025-2026", "2025/2027", "9999/0000"}) {
            assertThrows(DataIntegrityViolationException.class,
                    () -> insertAnnual(studentId, year, (short) 1, userId));
        }
        for (short level : new short[]{0, 5}) {
            assertThrows(DataIntegrityViolationException.class,
                    () -> insertAnnual(studentId, "2026/2027", level, userId));
        }
    }

    @Test
    void moduleConstraintsRejectDuplicatesAndInvalidEnumsAndApplyDefault() {
        long registrationId = insertModule(annualId, moduleId, "OPTIONAL", null, userId);
        assertEquals("ACTIVE", jdbc.queryForObject(
                "SELECT registration_status FROM student_module_registrations WHERE id = ?",
                String.class, registrationId));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertModule(annualId, moduleId, "AUXILIARY", "ACTIVE", userId));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE student_module_registrations SET registration_category = 'INVALID' WHERE id = ?",
                        registrationId));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE student_module_registrations SET registration_status = 'INVALID' WHERE id = ?",
                        registrationId));
        jdbc.update("UPDATE student_module_registrations SET registration_category = 'AUXILIARY' WHERE id = ?",
                registrationId);
        jdbc.update("UPDATE student_module_registrations SET registration_category = 'COMPULSORY' WHERE id = ?",
                registrationId);
        jdbc.update("UPDATE student_module_registrations SET registration_status = 'DROPPED' WHERE id = ?",
                registrationId);
        assertEquals("DROPPED", jdbc.queryForObject(
                "SELECT registration_status FROM student_module_registrations WHERE id = ?",
                String.class, registrationId));
    }

    @Test
    void foreignKeysRejectMissingParentsAndPreventParentDeletion() {
        long absentId = Long.MAX_VALUE;
        assertThrows(DataIntegrityViolationException.class,
                () -> insertAnnual(absentId, "2026/2027", (short) 1, userId));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertAnnual(studentId, "2026/2027", (short) 1, absentId));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertModule(absentId, moduleId, "OPTIONAL", "ACTIVE", userId));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertModule(annualId, absentId, "OPTIONAL", "ACTIVE", userId));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertModule(annualId, moduleId, "OPTIONAL", "ACTIVE", absentId));

        insertModule(annualId, moduleId, "OPTIONAL", "ACTIVE", userId);
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM students WHERE id = ?", studentId));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM course_modules WHERE module_id = ?", moduleId));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM student_annual_registrations WHERE id = ?", annualId));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM users WHERE id = ?", userId));
    }

    private long insertAnnual(long student, String year, short level, long creator) {
        return jdbc.queryForObject("""
                INSERT INTO student_annual_registrations(student_id, academic_year, academic_level, created_by)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, student, year, level, creator);
    }

    private long insertModule(long annual, long module, String category, String status, long creator) {
        if (status == null) {
            return jdbc.queryForObject("""
                    INSERT INTO student_module_registrations(
                        annual_registration_id, module_id, registration_category, created_by)
                    VALUES (?, ?, ?, ?) RETURNING id
                    """, Long.class, annual, module, category, creator);
        }
        return jdbc.queryForObject("""
                INSERT INTO student_module_registrations(
                    annual_registration_id, module_id, registration_category, registration_status, created_by)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, Long.class, annual, module, category, status, creator);
    }

    private void assertTestDatabase() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertEquals("ferp_test", connection.getCatalog(), "Tests must only use ferp_test");
        }
    }
}
