package com.ferp.backend.service;

import com.ferp.backend.dto.StudentAnnualRegistrationRequest.ModuleSelection;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.dto.StudentModuleAddDropRequest;
import com.ferp.backend.dto.StudentModuleAddDropRequest.DropSelection;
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

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentModuleAddDropServiceTest {

    @Mock private StudentRepository students;
    @Mock private CourseModuleRepository modules;
    @Mock private StudentAnnualRegistrationRepository annualRegistrations;
    @Mock private StudentModuleRegistrationRepository moduleRegistrations;
    @Mock private UserRepository users;
    @InjectMocks private StudentAnnualRegistrationService service;

    private User staff;
    private User originalStaff;
    private StudentAnnualRegistration annual;
    private CourseModule compulsory;
    private CourseModule optional;
    private CourseModule auxiliary;
    private CourseModule semesterOne;

    @BeforeEach
    void setUp() {
        staff = new User("junior", "hash", UserRole.JUNIOR_STAFF);
        staff.setActive(true);
        staff.setMustChangePassword(false);
        originalStaff = new User("original", "hash", UserRole.JUNIOR_STAFF);
        Student student = new Student();
        student.setRegistrationNumber("EC/2021/067");
        student.setNameWithInitials("A. Student");
        student.setFullName("Anu Student");
        annual = new StudentAnnualRegistration();
        ReflectionTestUtils.setField(annual, "id", 50L);
        annual.setStudent(student);
        annual.setAcademicYear("2023/2024");
        annual.setAcademicLevel((short) 3);
        compulsory = module(20L, "COSC 12013", (short) 2, (short) 3);
        optional = module(10L, "ELEC 12012", (short) 2, (short) 2);
        auxiliary = module(30L, "MATH 12011", (short) 2, (short) 1);
        semesterOne = module(40L, "PHYS 11001", (short) 1, (short) 1);
    }

    private CourseModule module(long id, String code, short semester, short credit) {
        CourseModule module = new CourseModule();
        ReflectionTestUtils.setField(module, "moduleId", id);
        module.setModuleCode(code);
        module.setModuleName(code + " name");
        module.setSemester(semester);
        module.setCreditValue(credit);
        return module;
    }

    private ModuleSelection add(CourseModule module, String category) {
        return new ModuleSelection(module.getModuleCode(), category);
    }

    private DropSelection drop(CourseModule module) {
        return new DropSelection(module.getModuleCode());
    }

    private StudentModuleAddDropRequest request(List<ModuleSelection> additions,
                                                List<DropSelection> drops) {
        return new StudentModuleAddDropRequest(additions, drops);
    }

    private void stubAnnual() {
        when(users.findByUsername("junior")).thenReturn(Optional.of(staff));
        when(annualRegistrations.findByIdForUpdate(50L)).thenReturn(Optional.of(annual));
    }

    private void stubModules(CourseModule... selected) {
        for (CourseModule module : selected) {
            when(modules.findByModuleCode(module.getModuleCode())).thenReturn(Optional.of(module));
            when(modules.findByIdForUpdate(module.getModuleId())).thenReturn(Optional.of(module));
        }
    }

    private StudentModuleRegistration row(CourseModule module,
                                          RegistrationCategory category,
                                          RegistrationStatus status) {
        StudentModuleRegistration registration = new StudentModuleRegistration();
        registration.setAnnualRegistration(annual);
        registration.setModule(module);
        registration.setRegistrationCategory(category);
        registration.setRegistrationStatus(status);
        registration.setCreatedBy(originalStaff);
        ReflectionTestUtils.setField(registration, "createdAt", Instant.parse("2023-01-01T00:00:00Z"));
        return registration;
    }

    @Test
    void addsAllCategoriesInSemesterTwoWithAttributionAndSortedLocks() {
        stubAnnual();
        stubModules(compulsory, optional, auxiliary);
        when(moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(50L)).thenReturn(List.of());
        StudentAnnualRegistrationResponse response = service.addDrop(50L,
                request(List.of(add(compulsory, "COMPULSORY"),
                        add(auxiliary, "AUXILIARY"), add(optional, "OPTIONAL")), List.of()),
                "junior");
        assertEquals(3, response.modules().size());
        assertEquals(3, response.compulsoryRegisteredCredits());
        assertEquals(2, response.optionalRegisteredCredits());
        assertEquals(1, response.auxiliaryRegisteredCredits());
        assertEquals(6, response.semesterIIRegisteredCredits());
        assertEquals(6, response.totalRegisteredCredits());
        assertTrue(compulsory.isEverAssigned());
        assertTrue(optional.isEverAssigned());
        assertTrue(auxiliary.isEverAssigned());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<StudentModuleRegistration>> saved = ArgumentCaptor.forClass(List.class);
        verify(moduleRegistrations).saveAllAndFlush(saved.capture());
        assertTrue(saved.getValue().stream().allMatch(row ->
                row.getCreatedBy() == staff && row.getRegistrationStatus() == RegistrationStatus.ACTIVE));
        InOrder order = inOrder(modules);
        order.verify(modules).findByIdForUpdate(10L);
        order.verify(modules).findByIdForUpdate(20L);
        order.verify(modules).findByIdForUpdate(30L);
    }

    @Test
    void dropsOptionalAndAuxiliaryWithoutDeletingOrChangingOriginalAttribution() {
        stubAnnual();
        stubModules(optional, auxiliary);
        StudentModuleRegistration optionalRow = row(optional, RegistrationCategory.OPTIONAL,
                RegistrationStatus.ACTIVE);
        StudentModuleRegistration auxiliaryRow = row(auxiliary, RegistrationCategory.AUXILIARY,
                RegistrationStatus.ACTIVE);
        StudentModuleRegistration compulsoryRow = row(compulsory, RegistrationCategory.COMPULSORY,
                RegistrationStatus.ACTIVE);
        when(moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(50L))
                .thenReturn(List.of(optionalRow, auxiliaryRow, compulsoryRow));
        StudentAnnualRegistrationResponse response = service.addDrop(50L,
                request(List.of(), List.of(drop(optional), drop(auxiliary))), "junior");
        assertEquals(RegistrationStatus.DROPPED, optionalRow.getRegistrationStatus());
        assertEquals(RegistrationStatus.DROPPED, auxiliaryRow.getRegistrationStatus());
        assertSame(originalStaff, optionalRow.getCreatedBy());
        assertEquals(Instant.parse("2023-01-01T00:00:00Z"), optionalRow.getCreatedAt());
        assertEquals(1, response.modules().size());
        assertEquals("COSC 12013", response.modules().getFirst().moduleCode());
        assertEquals(3, response.totalRegisteredCredits());
        assertEquals(0, response.optionalRegisteredCredits());
        assertEquals(0, response.auxiliaryRegisteredCredits());
        assertEquals(3, response.semesterIIRegisteredCredits());
        verify(moduleRegistrations, never()).delete(any());
    }

    @Test
    void reactivatesDroppedRegistrationWithNewCategoryAndOriginalAttribution() {
        stubAnnual();
        stubModules(optional);
        StudentModuleRegistration dropped = row(optional, RegistrationCategory.OPTIONAL,
                RegistrationStatus.DROPPED);
        when(moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(50L))
                .thenReturn(List.of(dropped));
        StudentAnnualRegistrationResponse response = service.addDrop(50L,
                request(List.of(add(optional, "AUXILIARY")), List.of()), "junior");
        assertEquals(RegistrationStatus.ACTIVE, dropped.getRegistrationStatus());
        assertEquals(RegistrationCategory.AUXILIARY, dropped.getRegistrationCategory());
        assertSame(originalStaff, dropped.getCreatedBy());
        assertEquals(Instant.parse("2023-01-01T00:00:00Z"), dropped.getCreatedAt());
        assertTrue(optional.isEverAssigned());
        assertEquals(1, response.modules().size());
        assertEquals(2, response.auxiliaryRegisteredCredits());
        verify(moduleRegistrations).saveAllAndFlush(List.of(dropped));
    }

    @Test
    void rejectsEmptyDuplicateContradictoryAndInvalidCategoriesBeforeDatabaseAccess() {
        List<StudentModuleAddDropRequest> invalid = List.of(
                request(List.of(), List.of()),
                request(List.of(add(optional, "OPTIONAL"), add(optional, "AUXILIARY")), List.of()),
                request(List.of(), List.of(drop(optional), drop(optional))),
                request(List.of(add(optional, "OPTIONAL")), List.of(drop(optional))),
                request(List.of(add(optional, "BAD")), List.of()),
                request(List.of(new ModuleSelection("BAD", "OPTIONAL")), List.of()));
        for (StudentModuleAddDropRequest item : invalid) {
            assertStatus(HttpStatus.BAD_REQUEST, () -> service.addDrop(50L, item, "junior"));
        }
        verifyNoInteractions(users, annualRegistrations, modules, moduleRegistrations);
    }

    @Test
    void rejectsMissingAnnualAndMissingModule() {
        when(users.findByUsername("junior")).thenReturn(Optional.of(staff));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.addDrop(50L,
                request(List.of(add(optional, "OPTIONAL")), List.of()), "junior"));
        when(annualRegistrations.findByIdForUpdate(50L)).thenReturn(Optional.of(annual));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.addDrop(50L,
                request(List.of(add(optional, "OPTIONAL")), List.of()), "junior"));
        verify(moduleRegistrations, never()).saveAllAndFlush(anyList());
    }

    @Test
    void rejectsSemesterOneChangesAndActiveAddition() {
        stubAnnual();
        stubModules(semesterOne, optional);
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.addDrop(50L,
                request(List.of(add(semesterOne, "OPTIONAL")), List.of()), "junior"));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.addDrop(50L,
                request(List.of(), List.of(drop(semesterOne))), "junior"));
        when(moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(50L)).thenReturn(
                List.of(row(optional, RegistrationCategory.OPTIONAL, RegistrationStatus.ACTIVE)));
        assertStatus(HttpStatus.CONFLICT, () -> service.addDrop(50L,
                request(List.of(add(optional, "OPTIONAL")), List.of()), "junior"));
        verify(moduleRegistrations, never()).saveAllAndFlush(anyList());
    }

    @Test
    void rejectsCompulsoryUnregisteredAndAlreadyDroppedModules() {
        stubAnnual();
        stubModules(compulsory, optional, auxiliary);
        when(moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(50L)).thenReturn(
                List.of(row(compulsory, RegistrationCategory.COMPULSORY, RegistrationStatus.ACTIVE),
                        row(optional, RegistrationCategory.OPTIONAL, RegistrationStatus.DROPPED)));
        assertStatus(HttpStatus.CONFLICT, () -> service.addDrop(50L,
                request(List.of(), List.of(drop(compulsory))), "junior"));
        assertStatus(HttpStatus.CONFLICT, () -> service.addDrop(50L,
                request(List.of(), List.of(drop(optional))), "junior"));
        assertStatus(HttpStatus.CONFLICT, () -> service.addDrop(50L,
                request(List.of(), List.of(drop(auxiliary))), "junior"));
        verify(moduleRegistrations, never()).saveAllAndFlush(anyList());
    }

    @Test
    void propagatesPersistenceFailureForTransactionRollback() {
        stubAnnual();
        stubModules(optional);
        when(moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(50L)).thenReturn(List.of());
        when(moduleRegistrations.saveAllAndFlush(anyList()))
                .thenThrow(new DataIntegrityViolationException("failed"));
        assertThrows(DataIntegrityViolationException.class, () -> service.addDrop(50L,
                request(List.of(add(optional, "OPTIONAL")), List.of()), "junior"));
        verify(modules, never()).flush();
    }

    @Test
    void mapsDatabaseUniquenessRaceToConflict() {
        stubAnnual();
        stubModules(optional);
        when(moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(50L)).thenReturn(List.of());
        ConstraintViolationException violation = mock(ConstraintViolationException.class);
        when(violation.getConstraintName())
                .thenReturn("uq_student_module_registration_annual_module");
        when(moduleRegistrations.saveAllAndFlush(anyList()))
                .thenThrow(new DataIntegrityViolationException("duplicate", violation));
        assertStatus(HttpStatus.CONFLICT, () -> service.addDrop(50L,
                request(List.of(add(optional, "OPTIONAL")), List.of()), "junior"));
        verify(modules, never()).flush();
    }

    private void assertStatus(HttpStatus status, Runnable action) {
        assertEquals(status,
                assertThrows(ResponseStatusException.class, action::run).getStatusCode());
    }
}
