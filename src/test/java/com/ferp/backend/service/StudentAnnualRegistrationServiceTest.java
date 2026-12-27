package com.ferp.backend.service;

import com.ferp.backend.dto.StudentAnnualRegistrationRequest;
import com.ferp.backend.dto.StudentAnnualRegistrationRequest.ModuleSelection;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentAnnualRegistration;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.StudentModuleRegistration.RegistrationCategory;
import com.ferp.backend.entity.StudentModuleRegistration.RegistrationStatus;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.StudentAnnualRegistrationRepository;
import com.ferp.backend.repository.StudentModuleRegistrationRepository;
import com.ferp.backend.repository.StudentRepository;
import com.ferp.backend.repository.UserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentAnnualRegistrationServiceTest {

    private static final String NUMBER = "EC/2021/067";
    private static final String YEAR = "2023/2024";

    @Mock private StudentRepository students;
    @Mock private CourseModuleRepository modules;
    @Mock private StudentAnnualRegistrationRepository annualRegistrations;
    @Mock private StudentModuleRegistrationRepository moduleRegistrations;
    @Mock private UserRepository users;
    @InjectMocks private StudentAnnualRegistrationService service;

    private Student student;
    private User staff;
    private CourseModule semesterOne;
    private CourseModule semesterTwo;
    private CourseModule auxiliary;

    @BeforeEach
    void fixtures() {
        student = new Student();
        ReflectionTestUtils.setField(student, "id", 1L);
        student.setRegistrationNumber(NUMBER);
        student.setNameWithInitials("A. Student");
        student.setFullName("Anu Student");
        staff = new User("junior", "hash", UserRole.JUNIOR_STAFF);
        staff.setActive(true);
        staff.setMustChangePassword(false);
        ReflectionTestUtils.setField(staff, "id", 2L);
        semesterOne = module(10L, "ELEC 11342", (short) 1, (short) 2);
        semesterTwo = module(20L, "COSC 12013", (short) 2, (short) 3);
        auxiliary = module(30L, "MATH 11001", (short) 1, (short) 1);
    }

    private CourseModule module(long id, String code, short semester, short credits) {
        CourseModule module = new CourseModule();
        ReflectionTestUtils.setField(module, "moduleId", id);
        module.setModuleCode(code);
        module.setModuleName(code + " name");
        module.setSemester(semester);
        module.setCreditValue(credits);
        return module;
    }

    private StudentAnnualRegistrationRequest request(ModuleSelection... selections) {
        return new StudentAnnualRegistrationRequest(NUMBER, YEAR, BigDecimal.valueOf(3),
                List.of(selections));
    }

    private ModuleSelection selected(String code, String category) {
        return new ModuleSelection(code, category);
    }

    private void stubStudentAndStaff() {
        when(users.findByUsername("junior")).thenReturn(Optional.of(staff));
        when(students.findByRegistrationNumber(NUMBER)).thenReturn(Optional.of(student));
        when(students.findByIdForUpdate(1L)).thenReturn(Optional.of(student));
    }

    private void stubModules(CourseModule... selected) {
        for (CourseModule module : selected) {
            when(modules.findByModuleCode(module.getModuleCode()))
                    .thenReturn(Optional.of(module));
            when(modules.findByIdForUpdate(module.getModuleId()))
                    .thenReturn(Optional.of(module));
        }
        when(annualRegistrations.saveAndFlush(any())).thenAnswer(invocation -> {
            StudentAnnualRegistration annual = invocation.getArgument(0);
            ReflectionTestUtils.setField(annual, "id", 50L);
            return annual;
        });
    }

    @Test
    void createsMultipleModulesWithStaffAttributionAndPermanentAssignment() {
        stubStudentAndStaff();
        stubModules(semesterOne, semesterTwo, auxiliary);
        StudentAnnualRegistrationResponse response = service.create(request(
                selected("COSC 12013", "COMPULSORY"),
                selected("ELEC 11342", "OPTIONAL"),
                selected("MATH 11001", "AUXILIARY")), "junior");

        assertEquals(50L, response.id());
        assertEquals(NUMBER, response.registrationNumber());
        assertEquals("Anu Student", response.fullName());
        assertEquals(3, response.modules().size());
        assertEquals(3, response.compulsoryRegisteredCredits());
        assertEquals(2, response.optionalRegisteredCredits());
        assertEquals(1, response.auxiliaryRegisteredCredits());
        assertEquals(6, response.totalRegisteredCredits());
        assertEquals(3, response.semesterIRegisteredCredits());
        assertEquals(3, response.semesterIIRegisteredCredits());
        assertTrue(semesterOne.isEverAssigned());
        assertTrue(semesterTwo.isEverAssigned());
        assertTrue(auxiliary.isEverAssigned());

        ArgumentCaptor<StudentAnnualRegistration> annual =
                ArgumentCaptor.forClass(StudentAnnualRegistration.class);
        verify(annualRegistrations).saveAndFlush(annual.capture());
        assertSame(student, annual.getValue().getStudent());
        assertSame(staff, annual.getValue().getCreatedBy());
        assertEquals(YEAR, annual.getValue().getAcademicYear());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<StudentModuleRegistration>> rows =
                ArgumentCaptor.forClass(List.class);
        verify(moduleRegistrations).saveAllAndFlush(rows.capture());
        assertEquals(3, rows.getValue().size());
        assertTrue(rows.getValue().stream().allMatch(row ->
                row.getCreatedBy() == staff && row.getAnnualRegistration() == annual.getValue()
                        && row.getRegistrationStatus() == RegistrationStatus.ACTIVE));
        assertEquals(List.of(RegistrationCategory.OPTIONAL,
                        RegistrationCategory.COMPULSORY, RegistrationCategory.AUXILIARY),
                rows.getValue().stream().map(StudentModuleRegistration::getRegistrationCategory).toList());
        InOrder order = inOrder(modules);
        order.verify(modules).findByIdForUpdate(10L);
        order.verify(modules).findByIdForUpdate(20L);
        order.verify(modules).findByIdForUpdate(30L);
        verify(modules).flush();
    }

    @Test
    void rejectsMalformedInputsBeforeDatabaseAccess() {
        List<StudentAnnualRegistrationRequest> invalid = List.of(
                new StudentAnnualRegistrationRequest("bad", YEAR, BigDecimal.valueOf(3),
                        List.of(selected("COSC 12013", "COMPULSORY"))),
                new StudentAnnualRegistrationRequest(NUMBER, "2023/2025", BigDecimal.valueOf(3),
                        List.of(selected("COSC 12013", "COMPULSORY"))),
                new StudentAnnualRegistrationRequest(NUMBER, YEAR, BigDecimal.valueOf(5),
                        List.of(selected("COSC 12013", "COMPULSORY"))),
                new StudentAnnualRegistrationRequest(NUMBER, YEAR, new BigDecimal("2.5"),
                        List.of(selected("COSC 12013", "COMPULSORY"))),
                new StudentAnnualRegistrationRequest(NUMBER, YEAR, BigDecimal.valueOf(3), List.of()),
                request(selected("COSC 12013", "INVALID")),
                request(selected("COSC 12013", "COMPULSORY"),
                        selected("cosc 12013", "OPTIONAL")));
        for (StudentAnnualRegistrationRequest input : invalid) {
            assertEquals(HttpStatus.BAD_REQUEST,
                    assertThrows(ResponseStatusException.class,
                            () -> service.create(input, "junior")).getStatusCode());
        }
        verifyNoInteractions(students, modules, annualRegistrations, moduleRegistrations, users);
    }

    @Test
    void rejectsMissingStaffStudentModuleAndExistingAnnualRegistration() {
        StudentAnnualRegistrationRequest input = request(selected("COSC 12013", "COMPULSORY"));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.create(input, "unknown"));
        when(users.findByUsername("junior")).thenReturn(Optional.of(staff));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.create(input, "junior"));
        when(students.findByRegistrationNumber(NUMBER)).thenReturn(Optional.of(student));
        when(students.findByIdForUpdate(1L)).thenReturn(Optional.of(student));
        when(annualRegistrations.existsByStudent_IdAndAcademicYear(1L, YEAR)).thenReturn(true);
        assertStatus(HttpStatus.CONFLICT, () -> service.create(input, "junior"));
        when(annualRegistrations.existsByStudent_IdAndAcademicYear(1L, YEAR)).thenReturn(false);
        assertStatus(HttpStatus.NOT_FOUND, () -> service.create(input, "junior"));
        verify(modules, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void checksStaffRoleAndLockedModuleCode() {
        StudentAnnualRegistrationRequest input = request(selected("COSC 12013", "COMPULSORY"));
        staff.setActive(false);
        when(users.findByUsername("junior")).thenReturn(Optional.of(staff));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.create(input, "junior"));
        staff.setActive(true);
        stubStudentAndStaff();
        when(modules.findByModuleCode("COSC 12013")).thenReturn(Optional.of(semesterTwo));
        when(modules.findByIdForUpdate(20L)).thenReturn(Optional.of(semesterTwo));
        semesterTwo.setModuleCode("COSC 12023");
        assertStatus(HttpStatus.NOT_FOUND, () -> service.create(input, "junior"));
        verify(annualRegistrations, never()).saveAndFlush(any());
    }

    @Test
    void mapsUniqueConstraintRaceToConflict() {
        stubStudentAndStaff();
        when(modules.findByModuleCode("COSC 12013")).thenReturn(Optional.of(semesterTwo));
        when(modules.findByIdForUpdate(20L)).thenReturn(Optional.of(semesterTwo));
        ConstraintViolationException violation = mock(ConstraintViolationException.class);
        when(violation.getConstraintName())
                .thenReturn("uq_student_annual_registration_student_year");
        when(annualRegistrations.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException("duplicate", violation));
        assertStatus(HttpStatus.CONFLICT, () -> service.create(
                request(selected("COSC 12013", "COMPULSORY")), "junior"));
        verifyNoInteractions(moduleRegistrations);
    }

    @Test
    void propagatesFailedModuleSaveForTransactionRollback() {
        stubStudentAndStaff();
        stubModules(semesterTwo);
        when(moduleRegistrations.saveAllAndFlush(anyList()))
                .thenThrow(new DataIntegrityViolationException("module save failed"));
        assertThrows(DataIntegrityViolationException.class, () -> service.create(
                request(selected("COSC 12013", "COMPULSORY")), "junior"));
        verify(modules, never()).flush();
    }

    @Test
    void retrievalCountsOnlyActiveRegistrationsAndCanIncludeDropped() {
        StudentAnnualRegistration annual = new StudentAnnualRegistration();
        ReflectionTestUtils.setField(annual, "id", 50L);
        annual.setStudent(student);
        annual.setAcademicYear(YEAR);
        annual.setAcademicLevel((short) 3);
        when(annualRegistrations.findById(50L)).thenReturn(Optional.of(annual));
        when(moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(50L)).thenReturn(List.of(
                row(semesterOne, RegistrationCategory.OPTIONAL, RegistrationStatus.ACTIVE),
                row(semesterTwo, RegistrationCategory.COMPULSORY, RegistrationStatus.DROPPED),
                row(auxiliary, RegistrationCategory.AUXILIARY, RegistrationStatus.ACTIVE)));
        StudentAnnualRegistrationResponse response = service.getById(50L);
        assertEquals(2, response.modules().size());
        assertEquals(110L, response.modules().getFirst().registrationId());
        StudentAnnualRegistrationResponse administrative = service.getById(50L, true);
        assertEquals(3, administrative.modules().size());
        assertEquals(RegistrationStatus.DROPPED,
                administrative.modules().get(1).registrationStatus());
        assertEquals((short) 2, response.modules().get(0).creditValue());
        assertEquals(0, response.compulsoryRegisteredCredits());
        assertEquals(2, response.optionalRegisteredCredits());
        assertEquals(1, response.auxiliaryRegisteredCredits());
        assertEquals(3, response.totalRegisteredCredits());
        assertEquals(3, response.semesterIRegisteredCredits());
        assertEquals(0, response.semesterIIRegisteredCredits());
    }

    @Test
    void searchesAnnualRegistrationsByOfficialNumber() {
        when(students.findByRegistrationNumber(NUMBER)).thenReturn(Optional.of(student));
        when(annualRegistrations.findByStudent_RegistrationNumberOrderByAcademicYearDesc(NUMBER))
                .thenReturn(List.of());
        assertTrue(service.getByRegistrationNumber(" ec/2021/067 ").isEmpty());
        assertStatus(HttpStatus.NOT_FOUND, () -> service.getByRegistrationNumber("ZZ/2021/001"));
    }

    private StudentModuleRegistration row(CourseModule module,
                                          RegistrationCategory category,
                                          RegistrationStatus status) {
        StudentModuleRegistration row = new StudentModuleRegistration();
        ReflectionTestUtils.setField(row, "id", module.getModuleId() + 100);
        row.setModule(module);
        row.setRegistrationCategory(category);
        row.setRegistrationStatus(status);
        return row;
    }

    private void assertStatus(HttpStatus expected, Runnable action) {
        assertEquals(expected,
                assertThrows(ResponseStatusException.class, action::run).getStatusCode());
    }
}
