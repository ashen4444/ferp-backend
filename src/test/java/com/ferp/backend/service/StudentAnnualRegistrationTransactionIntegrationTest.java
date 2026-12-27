package com.ferp.backend.service;

import com.ferp.backend.dto.StudentAnnualRegistrationRequest;
import com.ferp.backend.dto.StudentAnnualRegistrationRequest.ModuleSelection;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.dto.StudentModuleAddDropRequest;
import com.ferp.backend.dto.StudentModuleAddDropRequest.DropSelection;
import com.ferp.backend.dto.StudentModuleCorrectionRequest;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.repository.StudentModuleRegistrationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
@ActiveProfiles("test")
class StudentAnnualRegistrationTransactionIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StudentAnnualRegistrationService service;
    @Autowired private StudentRegistrationCorrectionService correctionService;
    @MockitoSpyBean private StudentModuleRegistrationRepository moduleRegistrations;

    private long staffId;
    private long seniorId;
    private long programmeId;
    private long studentId;
    private long firstModuleId;
    private long secondModuleId;
    private long thirdModuleId;
    private String registrationNumber;
    private String firstCode;
    private String secondCode;
    private String thirdCode;
    private String username;
    private String seniorUsername;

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
                || jdbc.queryForObject("SELECT COUNT(*) FROM course_modules WHERE module_code IN (?, ?, ?)",
                Long.class, letters + " 11001", letters + " 12012", letters + " 12023") != 0);
        username = "registration-phase2-" + token;
        seniorUsername = "registration-senior-" + token;
        registrationNumber = prefix + "/2021/001";
        firstCode = letters + " 11001";
        secondCode = letters + " 12012";
        thirdCode = letters + " 12023";
        staffId = jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', 'JUNIOR_STAFF', true, false) RETURNING id
                """, Long.class, username);
        seniorId = jdbc.queryForObject("""
                INSERT INTO users(username, password_hash, role, is_active, must_change_password)
                VALUES (?, 'test-hash', 'SENIOR_STAFF', true, false) RETURNING id
                """, Long.class, seniorUsername);
        programmeId = jdbc.queryForObject("""
                INSERT INTO degree_programmes(programme_code, programme_name, duration_years, registration_prefix)
                VALUES (?, 'Registration transaction test', 4, ?) RETURNING id
                """, Long.class, letters, prefix);
        studentId = jdbc.queryForObject("""
                INSERT INTO students(registration_number, name_with_initials, full_name,
                    university_email, phone_number, degree_programme_id, intake_academic_year)
                VALUES (?, 'T. Student', 'Transaction Test Student', ?, ?, ?, '2021/2022') RETURNING id
                """, Long.class, registrationNumber, token + "@stu.kln.ac.lk", phone, programmeId);
        firstModuleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Semester one test module', 1, 1, 1) RETURNING module_id
                """, Long.class, firstCode);
        secondModuleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Semester two test module', 1, 2, 2) RETURNING module_id
                """, Long.class, secondCode);
        thirdModuleId = jdbc.queryForObject("""
                INSERT INTO course_modules(module_code, module_name, year_of_study, semester, credit_value)
                VALUES (?, 'Additional semester two test module', 1, 2, 3) RETURNING module_id
                """, Long.class, thirdCode);
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (staffId == 0) return;
        assertTestDatabase();
        jdbc.update("DELETE FROM student_module_registrations WHERE annual_registration_id IN " +
                "(SELECT id FROM student_annual_registrations WHERE student_id = ?)", studentId);
        jdbc.update("DELETE FROM student_annual_registrations WHERE student_id = ?", studentId);
        jdbc.update("DELETE FROM course_modules WHERE module_id IN (?, ?, ?)",
                firstModuleId, secondModuleId, thirdModuleId);
        jdbc.update("DELETE FROM students WHERE id = ?", studentId);
        jdbc.update("DELETE FROM degree_programmes WHERE id = ?", programmeId);
        jdbc.update("DELETE FROM users WHERE id = ?", staffId);
        jdbc.update("DELETE FROM users WHERE id = ?", seniorId);
    }

    @Test
    void commitsWholeRegistrationAndPermanentModuleFlags() {
        StudentAnnualRegistrationResponse created = service.create(request(), username);
        assertNotNull(created.id());
        assertEquals(registrationNumber, created.registrationNumber());
        assertEquals(2, created.modules().size());
        assertEquals(3, created.totalRegisteredCredits());
        assertEquals(1, created.semesterIRegisteredCredits());
        assertEquals(2, created.semesterIIRegisteredCredits());
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM student_annual_registrations WHERE id = ? AND created_by = ?",
                Integer.class, created.id(), staffId));
        assertEquals(2, jdbc.queryForObject("""
                SELECT COUNT(*) FROM student_module_registrations
                WHERE annual_registration_id = ? AND created_by = ?
                  AND registration_status = 'ACTIVE'
                """, Integer.class, created.id(), staffId));
        assertTrue(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, firstModuleId));
        assertTrue(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, secondModuleId));
        assertEquals(3, service.getById(created.id()).totalRegisteredCredits());
        assertNotNull(service.getById(created.id()).modules().getFirst().registrationId());
        assertEquals(1, service.getByRegistrationNumber(registrationNumber).size());
    }

    @Test
    void rollsBackAnnualAndModuleUpdatesWhenModuleSaveFails() {
        doThrow(new DataIntegrityViolationException("simulated module insertion failure"))
                .when(moduleRegistrations).saveAllAndFlush(anyList());
        assertThrows(DataIntegrityViolationException.class,
                () -> service.create(request(), username));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM student_annual_registrations WHERE student_id = ?",
                Integer.class, studentId));
        assertFalse(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, firstModuleId));
        assertFalse(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, secondModuleId));
    }

    @Test
    void addDropPersistsStatusReactivationAndActiveCreditTotals() {
        long annualId = service.create(request(), username).id();
        long originalRowId = jdbc.queryForObject("""
                SELECT id FROM student_module_registrations
                WHERE annual_registration_id = ? AND module_id = ?
                """, Long.class, annualId, secondModuleId);
        Timestamp originalCreatedAt = jdbc.queryForObject("""
                SELECT created_at FROM student_module_registrations WHERE id = ?
                """, Timestamp.class, originalRowId);
        StudentAnnualRegistrationResponse changed = service.addDrop(annualId,
                new StudentModuleAddDropRequest(
                        List.of(new ModuleSelection(thirdCode, "AUXILIARY")),
                        List.of(new DropSelection(secondCode))), username);
        assertEquals(2, changed.modules().size());
        assertEquals(1, changed.semesterIRegisteredCredits());
        assertEquals(3, changed.semesterIIRegisteredCredits());
        assertEquals(4, changed.totalRegisteredCredits());
        assertEquals(2, service.getById(annualId).modules().size());
        assertEquals(3, service.getById(annualId, true).modules().size());
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM student_module_registrations
                WHERE id = ? AND registration_status = 'DROPPED' AND created_by = ?
                """, Integer.class, originalRowId, staffId));
        assertEquals(originalCreatedAt, jdbc.queryForObject(
                "SELECT created_at FROM student_module_registrations WHERE id = ?",
                Timestamp.class, originalRowId));
        assertTrue(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, thirdModuleId));

        StudentAnnualRegistrationResponse reactivated = service.addDrop(annualId,
                new StudentModuleAddDropRequest(
                        List.of(new ModuleSelection(secondCode, "OPTIONAL")), List.of()), username);
        assertEquals(6, reactivated.totalRegisteredCredits());
        assertEquals(3, jdbc.queryForObject("""
                SELECT COUNT(*) FROM student_module_registrations WHERE annual_registration_id = ?
                """, Integer.class, annualId));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM student_module_registrations
                WHERE id = ? AND registration_status = 'ACTIVE'
                """, Integer.class, originalRowId));
        assertEquals(originalCreatedAt, jdbc.queryForObject(
                "SELECT created_at FROM student_module_registrations WHERE id = ?",
                Timestamp.class, originalRowId));
    }

    @Test
    void addDropFailureRollsBackBothModuleChangesAndPermanentFlag() {
        long annualId = service.create(request(), username).id();
        doThrow(new DataIntegrityViolationException("simulated add/drop insertion failure"))
                .when(moduleRegistrations).saveAllAndFlush(anyList());
        assertThrows(DataIntegrityViolationException.class, () -> service.addDrop(annualId,
                new StudentModuleAddDropRequest(
                        List.of(new ModuleSelection(thirdCode, "AUXILIARY")),
                        List.of(new DropSelection(secondCode))), username));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM student_module_registrations
                WHERE annual_registration_id = ? AND module_id = ? AND registration_status = 'ACTIVE'
                """, Integer.class, annualId, secondModuleId));
        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM student_module_registrations
                WHERE annual_registration_id = ? AND module_id = ?
                """, Integer.class, annualId, thirdModuleId));
        assertFalse(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, thirdModuleId));
    }

    @Test
    void seniorCorrectionsPersistCategoryAndReplacementWithoutLosingOldProtection() {
        long annualId = service.create(request(), username).id();
        long registrationId = moduleRegistrationId(annualId, secondModuleId);
        StudentAnnualRegistrationResponse categoryCorrected = correctionService.correct(
                annualId, registrationId,
                new StudentModuleCorrectionRequest(null, "AUXILIARY"), seniorUsername);
        assertEquals(2, categoryCorrected.auxiliaryRegisteredCredits());
        assertEquals(0, categoryCorrected.optionalRegisteredCredits());

        StudentAnnualRegistrationResponse moduleCorrected = correctionService.correct(
                annualId, registrationId,
                new StudentModuleCorrectionRequest(thirdCode, "OPTIONAL"), seniorUsername);
        assertEquals(4, moduleCorrected.totalRegisteredCredits());
        assertEquals(1, moduleCorrected.semesterIRegisteredCredits());
        assertEquals(3, moduleCorrected.semesterIIRegisteredCredits());
        assertEquals(thirdModuleId, jdbc.queryForObject(
                "SELECT module_id FROM student_module_registrations WHERE id = ?",
                Long.class, registrationId));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM student_module_registrations
                WHERE id = ? AND created_by = ? AND registration_category = 'OPTIONAL'
                """, Integer.class, registrationId, staffId));
        assertTrue(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, secondModuleId));
        assertTrue(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, thirdModuleId));
        ResponseStatusException duplicate = assertThrows(ResponseStatusException.class,
                () -> correctionService.correct(annualId, registrationId,
                        new StudentModuleCorrectionRequest(firstCode, null), seniorUsername));
        assertEquals(HttpStatus.CONFLICT, duplicate.getStatusCode());
    }

    @Test
    void seniorRemovalKeepsAnnualAndOldModuleProtection() {
        long annualId = service.create(request(), username).id();
        long registrationId = moduleRegistrationId(annualId, secondModuleId);
        correctionService.remove(annualId, registrationId, seniorUsername);
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM student_module_registrations WHERE id = ?",
                Integer.class, registrationId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM student_annual_registrations WHERE id = ?",
                Integer.class, annualId));
        assertTrue(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, secondModuleId));
        assertEquals(1, service.getById(annualId).totalRegisteredCredits());
    }

    @Test
    void correctionFailureRollsBackModuleReplacementAndAssignmentFlag() {
        long annualId = service.create(request(), username).id();
        long registrationId = moduleRegistrationId(annualId, secondModuleId);
        doThrow(new DataIntegrityViolationException("simulated protected registration"))
                .when(moduleRegistrations).saveAndFlush(any(StudentModuleRegistration.class));
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> correctionService.correct(annualId, registrationId,
                        new StudentModuleCorrectionRequest(thirdCode, null), seniorUsername));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(secondModuleId, jdbc.queryForObject(
                "SELECT module_id FROM student_module_registrations WHERE id = ?",
                Long.class, registrationId));
        assertFalse(jdbc.queryForObject(
                "SELECT ever_assigned FROM course_modules WHERE module_id = ?",
                Boolean.class, thirdModuleId));
    }

    @Test
    void protectedRemovalConflictRollsBackDeletion() {
        long annualId = service.create(request(), username).id();
        long registrationId = moduleRegistrationId(annualId, secondModuleId);
        doThrow(new DataIntegrityViolationException("simulated dependent record"))
                .when(moduleRegistrations).flush();
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> correctionService.remove(annualId, registrationId, seniorUsername));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM student_module_registrations WHERE id = ?",
                Integer.class, registrationId));
    }

    private long moduleRegistrationId(long annualId, long moduleId) {
        return jdbc.queryForObject("""
                SELECT id FROM student_module_registrations
                WHERE annual_registration_id = ? AND module_id = ?
                """, Long.class, annualId, moduleId);
    }

    private StudentAnnualRegistrationRequest request() {
        return new StudentAnnualRegistrationRequest(registrationNumber, "2023/2024", BigDecimal.valueOf(3),
                List.of(new ModuleSelection(firstCode, "COMPULSORY"),
                        new ModuleSelection(secondCode, "OPTIONAL")));
    }

    private void assertTestDatabase() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertEquals("ferp_test", connection.getCatalog(),
                    "Tests must only use ferp_test");
        }
    }
}
