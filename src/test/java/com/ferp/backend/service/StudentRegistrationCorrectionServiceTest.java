package com.ferp.backend.service;

import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.dto.StudentModuleCorrectionRequest;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentAnnualRegistration;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.StudentModuleRegistration.RegistrationCategory;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.StudentAnnualRegistrationRepository;
import com.ferp.backend.repository.StudentModuleRegistrationRepository;
import com.ferp.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class StudentRegistrationCorrectionServiceTest {

    @Mock private StudentAnnualRegistrationRepository annualRegistrations;
    @Mock private StudentModuleRegistrationRepository moduleRegistrations;
    @Mock private CourseModuleRepository modules;
    @Mock private UserRepository users;
    @Mock private StudentAnnualRegistrationService registrationService;
    @InjectMocks private StudentRegistrationCorrectionService service;

    private User senior;
    private StudentAnnualRegistration annual;
    private StudentModuleRegistration registration;
    private CourseModule original;
    private CourseModule replacement;

    @BeforeEach
    void setUp() {
        senior = new User("senior", "hash", UserRole.SENIOR_STAFF);
        senior.setActive(true);
        senior.setMustChangePassword(false);
        Student student = new Student();
        student.setRegistrationNumber("EC/2021/067");
        student.setNameWithInitials("A. Student");
        student.setFullName("Anu Student");
        annual = new StudentAnnualRegistration();
        ReflectionTestUtils.setField(annual, "id", 50L);
        annual.setStudent(student);
        annual.setAcademicYear("2023/2024");
        annual.setAcademicLevel((short) 3);
        original = module(20L, "COSC 12013", (short) 3);
        replacement = module(10L, "ELEC 12012", (short) 2);
        registration = new StudentModuleRegistration();
        ReflectionTestUtils.setField(registration, "id", 100L);
        registration.setAnnualRegistration(annual);
        registration.setModule(original);
        registration.setRegistrationCategory(RegistrationCategory.COMPULSORY);
        registration.setCreatedBy(senior);
        ReflectionTestUtils.setField(registration, "createdAt",
                Instant.parse("2023-01-01T00:00:00Z"));
    }

    private CourseModule module(long id, String code, short credit) {
        CourseModule module = new CourseModule();
        ReflectionTestUtils.setField(module, "moduleId", id);
        module.setModuleCode(code);
        module.setModuleName(code + " name");
        module.setCreditValue(credit);
        module.setSemester((short) 2);
        return module;
    }

    private StudentAnnualRegistrationResponse response() {
        return new StudentAnnualRegistrationResponse(50L, "EC/2021/067",
                "A. Student", "Anu Student", "2023/2024", (short) 3,
                List.of(), 0, 0, 0, 0, 0, 0);
    }

    private void stubSeniorAndOwnedRegistration() {
        when(users.findByUsername("senior")).thenReturn(Optional.of(senior));
        when(annualRegistrations.findByIdForUpdate(50L)).thenReturn(Optional.of(annual));
        when(moduleRegistrations.findById(100L)).thenReturn(Optional.of(registration));
    }

    private void stubOldLockAndRegistrationLock() {
        when(modules.findByIdForUpdate(20L)).thenReturn(Optional.of(original));
        when(moduleRegistrations.findByIdAndAnnualIdForUpdate(100L, 50L))
                .thenReturn(Optional.of(registration));
    }

    @Test
    void correctsCategoryWithoutChangingModuleOrOriginalAttribution() {
        stubSeniorAndOwnedRegistration();
        stubOldLockAndRegistrationLock();
        when(registrationService.getById(50L, true)).thenReturn(response());
        StudentAnnualRegistrationResponse result = service.correct(50L, 100L,
                new StudentModuleCorrectionRequest(null, "OPTIONAL"), "senior");
        assertEquals(50L, result.id());
        assertEquals(RegistrationCategory.OPTIONAL, registration.getRegistrationCategory());
        assertSame(original, registration.getModule());
        assertSame(senior, registration.getCreatedBy());
        assertEquals(Instant.parse("2023-01-01T00:00:00Z"), registration.getCreatedAt());
        assertTrue(original.isEverAssigned());
        verify(moduleRegistrations).saveAndFlush(registration);
    }

    @Test
    void replacesModuleUnderSortedLocksAndKeepsBothModulesPermanentlyAssigned() {
        stubSeniorAndOwnedRegistration();
        stubOldLockAndRegistrationLock();
        when(modules.findByModuleCode("ELEC 12012")).thenReturn(Optional.of(replacement));
        when(modules.findByIdForUpdate(10L)).thenReturn(Optional.of(replacement));
        when(registrationService.getById(50L, true)).thenReturn(response());
        service.correct(50L, 100L,
                new StudentModuleCorrectionRequest("elec 12012", null), "senior");
        assertSame(replacement, registration.getModule());
        assertEquals(RegistrationCategory.COMPULSORY, registration.getRegistrationCategory());
        assertTrue(original.isEverAssigned());
        assertTrue(replacement.isEverAssigned());
        InOrder order = inOrder(modules);
        order.verify(modules).findByIdForUpdate(10L);
        order.verify(modules).findByIdForUpdate(20L);
        verify(modules).flush();
    }

    @Test
    void rejectsDuplicateReplacement() {
        stubSeniorAndOwnedRegistration();
        stubOldLockAndRegistrationLock();
        when(modules.findByModuleCode("ELEC 12012")).thenReturn(Optional.of(replacement));
        when(modules.findByIdForUpdate(10L)).thenReturn(Optional.of(replacement));
        when(moduleRegistrations.existsByAnnualRegistration_IdAndModule_ModuleIdAndIdNot(
                50L, 10L, 100L)).thenReturn(true);
        assertStatus(HttpStatus.CONFLICT, () -> service.correct(50L, 100L,
                new StudentModuleCorrectionRequest("ELEC 12012", null), "senior"));
        verify(moduleRegistrations, never()).saveAndFlush(any());
    }

    @Test
    void validatesInputAndRejectsNoOpCorrections() {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.correct(50L, 100L,
                new StudentModuleCorrectionRequest(null, null), "senior"));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.correct(50L, 100L,
                new StudentModuleCorrectionRequest("BAD", null), "senior"));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.correct(50L, 100L,
                new StudentModuleCorrectionRequest(null, "INVALID"), "senior"));
        verifyNoInteractions(users, annualRegistrations, moduleRegistrations, modules);

        stubSeniorAndOwnedRegistration();
        stubOldLockAndRegistrationLock();
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.correct(50L, 100L,
                new StudentModuleCorrectionRequest(null, "COMPULSORY"), "senior"));
        verify(moduleRegistrations, never()).saveAndFlush(any());
    }

    @Test
    void rejectsMissingAnnualWrongOwnershipAndMissingReplacement() {
        when(users.findByUsername("senior")).thenReturn(Optional.of(senior));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.correct(50L, 100L,
                new StudentModuleCorrectionRequest(null, "OPTIONAL"), "senior"));
        when(annualRegistrations.findByIdForUpdate(50L)).thenReturn(Optional.of(annual));
        StudentAnnualRegistration other = new StudentAnnualRegistration();
        ReflectionTestUtils.setField(other, "id", 99L);
        registration.setAnnualRegistration(other);
        when(moduleRegistrations.findById(100L)).thenReturn(Optional.of(registration));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.correct(50L, 100L,
                new StudentModuleCorrectionRequest(null, "OPTIONAL"), "senior"));
        registration.setAnnualRegistration(annual);
        assertStatus(HttpStatus.NOT_FOUND, () -> service.correct(50L, 100L,
                new StudentModuleCorrectionRequest("ELEC 12012", null), "senior"));
    }

    @Test
    void rejectsNonSeniorAccount() {
        User junior = new User("junior", "hash", UserRole.JUNIOR_STAFF);
        junior.setActive(true);
        junior.setMustChangePassword(false);
        when(users.findByUsername("junior")).thenReturn(Optional.of(junior));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.correct(50L, 100L,
                new StudentModuleCorrectionRequest(null, "OPTIONAL"), "junior"));
        verifyNoInteractions(annualRegistrations, moduleRegistrations, modules);
    }

    @Test
    void removesOnlyTheModuleRegistrationAndKeepsPermanentModuleFlag() {
        stubSeniorAndOwnedRegistration();
        stubOldLockAndRegistrationLock();
        service.remove(50L, 100L, "senior");
        assertTrue(original.isEverAssigned());
        verify(moduleRegistrations).delete(registration);
        verify(moduleRegistrations).flush();
        verify(annualRegistrations, never()).delete(any());
    }

    @Test
    void mapsProtectedDeletionToConflict() {
        stubSeniorAndOwnedRegistration();
        stubOldLockAndRegistrationLock();
        doThrow(new DataIntegrityViolationException("dependent row"))
                .when(moduleRegistrations).flush();
        assertStatus(HttpStatus.CONFLICT, () -> service.remove(50L, 100L, "senior"));
        verify(modules, never()).flush();
    }

    @Test
    void rejectsDeletionOfRegistrationFromAnotherAnnualRecord() {
        when(users.findByUsername("senior")).thenReturn(Optional.of(senior));
        when(annualRegistrations.findByIdForUpdate(50L)).thenReturn(Optional.of(annual));
        StudentAnnualRegistration other = new StudentAnnualRegistration();
        ReflectionTestUtils.setField(other, "id", 99L);
        registration.setAnnualRegistration(other);
        when(moduleRegistrations.findById(100L)).thenReturn(Optional.of(registration));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.remove(50L, 100L, "senior"));
        verify(moduleRegistrations, never()).delete(any());
    }

    private void assertStatus(HttpStatus expected, Runnable action) {
        assertEquals(expected,
                assertThrows(ResponseStatusException.class, action::run).getStatusCode());
    }
}
