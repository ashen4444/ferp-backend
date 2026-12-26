package com.ferp.backend.service;

import com.ferp.backend.dto.CourseModuleRequest;
import com.ferp.backend.dto.CourseModuleResponse;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.repository.CourseModuleRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CourseModuleServiceTest {

    @Mock
    private CourseModuleRepository repository;

    @InjectMocks
    private CourseModuleService service;

    private static CourseModuleRequest request(String code, String name,
                                               BigDecimal year, BigDecimal semester,
                                               BigDecimal credit) {
        return new CourseModuleRequest(code, name, year, semester, credit);
    }

    private static CourseModuleRequest validRequest() {
        return request("COSC 12013", "Introduction to Computer Science",
                BigDecimal.ONE, BigDecimal.valueOf(2), BigDecimal.valueOf(3));
    }

    private static CourseModule existingModule() {
        CourseModule module = new CourseModule();
        module.setModuleCode("COSC 12013");
        module.setModuleName("Introduction to Computer Science");
        module.setYearOfStudy((short) 1);
        module.setSemester((short) 2);
        module.setCreditValue((short) 3);
        return module;
    }

    private static Stream<Arguments> invalidRequests() {
        CourseModuleRequest valid = validRequest();
        return Stream.of(
                Arguments.of("missing request", null),
                Arguments.of("missing code", request(null, valid.moduleName(), valid.yearOfStudy(), valid.semester(), valid.creditValue())),
                Arguments.of("short prefix", request("CSC 12013", valid.moduleName(), valid.yearOfStudy(), valid.semester(), valid.creditValue())),
                Arguments.of("invalid spacing", request("COSC  12013", valid.moduleName(), valid.yearOfStudy(), valid.semester(), valid.creditValue())),
                Arguments.of("invalid year digit", request("COSC 52013", valid.moduleName(), valid.yearOfStudy(), valid.semester(), valid.creditValue())),
                Arguments.of("invalid semester digit", request("COSC 13013", valid.moduleName(), valid.yearOfStudy(), valid.semester(), valid.creditValue())),
                Arguments.of("invalid credit digit", request("COSC 12010", valid.moduleName(), valid.yearOfStudy(), valid.semester(), valid.creditValue())),
                Arguments.of("blank name", request(valid.moduleCode(), "  ", valid.yearOfStudy(), valid.semester(), valid.creditValue())),
                Arguments.of("long name", request(valid.moduleCode(), "x".repeat(201), valid.yearOfStudy(), valid.semester(), valid.creditValue())),
                Arguments.of("missing year", request(valid.moduleCode(), valid.moduleName(), null, valid.semester(), valid.creditValue())),
                Arguments.of("year out of range", request(valid.moduleCode(), valid.moduleName(), BigDecimal.valueOf(5), valid.semester(), valid.creditValue())),
                Arguments.of("fractional year", request(valid.moduleCode(), valid.moduleName(), new BigDecimal("1.5"), valid.semester(), valid.creditValue())),
                Arguments.of("missing semester", request(valid.moduleCode(), valid.moduleName(), valid.yearOfStudy(), null, valid.creditValue())),
                Arguments.of("semester out of range", request(valid.moduleCode(), valid.moduleName(), valid.yearOfStudy(), BigDecimal.valueOf(3), valid.creditValue())),
                Arguments.of("missing credit", request(valid.moduleCode(), valid.moduleName(), valid.yearOfStudy(), valid.semester(), null)),
                Arguments.of("credit out of range", request(valid.moduleCode(), valid.moduleName(), valid.yearOfStudy(), valid.semester(), BigDecimal.TEN)),
                Arguments.of("year mismatch", request(valid.moduleCode(), valid.moduleName(), BigDecimal.valueOf(2), valid.semester(), valid.creditValue())),
                Arguments.of("semester mismatch", request(valid.moduleCode(), valid.moduleName(), valid.yearOfStudy(), BigDecimal.ONE, valid.creditValue())),
                Arguments.of("credit mismatch", request(valid.moduleCode(), valid.moduleName(), valid.yearOfStudy(), valid.semester(), BigDecimal.valueOf(2)))
        );
    }

    @Test
    void createsNormalizedModuleWithUnassignedFlag() {
        when(repository.saveAndFlush(any(CourseModule.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CourseModuleResponse response = service.createModule(request(
                "  cosc 12013  ", "  Introduction to Computer Science  ",
                BigDecimal.ONE, BigDecimal.valueOf(2), BigDecimal.valueOf(3)));

        assertEquals("COSC 12013", response.moduleCode());
        assertEquals("Introduction to Computer Science", response.moduleName());
        assertEquals((short) 1, response.yearOfStudy());
        assertEquals((short) 2, response.semester());
        assertEquals((short) 3, response.creditValue());
        assertFalse(response.everAssigned());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    void rejectsInvalidRequest(String scenario, CourseModuleRequest request) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.createModule(request));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsDuplicateCode() {
        when(repository.existsByModuleCode("COSC 12013")).thenReturn(true);
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.createModule(validRequest()));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void mapsDatabaseUniquenessRaceToConflict() {
        ConstraintViolationException violation = mock(ConstraintViolationException.class);
        when(violation.getConstraintName()).thenReturn("uq_course_modules_module_code");
        when(repository.saveAndFlush(any(CourseModule.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate", violation));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.createModule(validRequest()));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void preservesOtherDatabaseFailures() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("other");
        when(repository.saveAndFlush(any(CourseModule.class))).thenThrow(failure);
        assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                () -> service.createModule(validRequest())));
    }

    @Test
    void listsAndSearchesInCodeOrder() {
        when(repository.findAllByOrderByModuleCodeAsc()).thenReturn(List.of(existingModule()));
        when(repository.findByModuleCodeContainingIgnoreCaseOrModuleNameContainingIgnoreCaseOrderByModuleCodeAsc("cOsC", "cOsC"))
                .thenReturn(List.of(existingModule()));

        assertEquals(1, service.getModules(null).size());
        assertEquals(1, service.getModules(" cOsC ").size());
        verify(repository).findByModuleCodeContainingIgnoreCaseOrModuleNameContainingIgnoreCaseOrderByModuleCodeAsc("cOsC", "cOsC");
    }

    @Test
    void retrievesModuleById() {
        when(repository.findById(1L)).thenReturn(Optional.of(existingModule()));
        assertEquals("COSC 12013", service.getModule(1L).moduleCode());
    }

    @Test
    void updatesUnassignedModuleUnderLock() {
        CourseModule module = existingModule();
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(module));
        when(repository.saveAndFlush(module)).thenReturn(module);

        CourseModuleResponse response = service.updateModule(1L, request(
                "ELEC 12342", "  Electronics  ", BigDecimal.ONE,
                BigDecimal.valueOf(2), BigDecimal.valueOf(2)));

        assertEquals("ELEC 12342", response.moduleCode());
        assertEquals("Electronics", response.moduleName());
        assertFalse(response.everAssigned());
        verify(repository).existsByModuleCodeAndModuleIdNot("ELEC 12342", 1L);
    }

    @Test
    void rejectsDuplicateCodeDuringUpdate() {
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(existingModule()));
        when(repository.existsByModuleCodeAndModuleIdNot("COSC 12013", 1L)).thenReturn(true);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.updateModule(1L, validRequest()));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void neverUpdatesAssignedModule() {
        CourseModule module = existingModule();
        module.setEverAssigned(true);
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(module));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.updateModule(1L, validRequest()));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void deletesUnassignedModuleUnderLock() {
        CourseModule module = existingModule();
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(module));
        service.deleteModule(1L);
        verify(repository).delete(module);
        verify(repository).flush();
    }

    @Test
    void neverDeletesAssignedModule() {
        CourseModule module = existingModule();
        module.setEverAssigned(true);
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(module));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.deleteModule(1L));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(repository, never()).delete(any());
    }

    @Test
    void mapsDependentDeleteFailureToConflict() {
        CourseModule module = existingModule();
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(module));
        doThrow(new DataIntegrityViolationException("foreign key"))
                .when(repository).flush();

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.deleteModule(1L));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void returnsNotFoundForMissingModule() {
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class,
                        () -> service.getModule(99L)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class,
                        () -> service.updateModule(99L, validRequest())).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class,
                        () -> service.deleteModule(99L)).getStatusCode());
    }
}
