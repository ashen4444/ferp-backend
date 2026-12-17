
package com.ferp.backend.service;

import com.ferp.backend.dto.DegreeProgrammeRequest;
import com.ferp.backend.dto.DegreeProgrammeResponse;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.repository.DegreeProgrammeRepository;
import com.ferp.backend.repository.StudentRepository;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DegreeProgrammeServiceTest {

    @Mock
    private DegreeProgrammeRepository repository;

    @Mock
    private StudentRepository studentRepository;

    @InjectMocks
    private DegreeProgrammeService service;

    private DegreeProgrammeRequest validRequest() {
        return new DegreeProgrammeRequest(
                "BS",
                "Biological Science",
                BigDecimal.valueOf(3),
                "BS"
        );
    }

    private DegreeProgramme existingProgramme() {

        DegreeProgramme programme = new DegreeProgramme();

        programme.setProgrammeCode("BS");
        programme.setProgrammeName("Biological Science");
        programme.setDurationYears((short) 3);
        programme.setRegistrationPrefix("BS");

        return programme;
    }

    @Test
    void shouldCreateAndNormalizeProgramme() {

        DegreeProgrammeRequest request =
                new DegreeProgrammeRequest(
                        " bs ",
                        " Biological Science ",
                        BigDecimal.valueOf(3),
                        " bs "
                );

        when(repository.saveAndFlush(any(DegreeProgramme.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        DegreeProgrammeResponse response =
                service.createProgramme(request);

        assertEquals("BS", response.programmeCode());
        assertEquals("Biological Science", response.programmeName());
        assertEquals(
                Short.valueOf((short) 3),
                response.durationYears()
        );
        assertEquals("BS", response.registrationPrefix());

        verify(repository).saveAndFlush(any(DegreeProgramme.class));
    }

    @ParameterizedTest
    @CsvSource({
            "B, Biological Science, 3, BS",
            "ABCDE, Biological Science, 3, BS",
            "B1, Biological Science, 3, BS",
            ", Biological Science, 3, BS",
            "BS, '', 3, BS",
            "BS, , 3, BS",
            "BS, Biological Science, 3, B",
            "BS, Biological Science, 3, BSS",
            "BS, Biological Science, 3, B1",
            "BS, Biological Science, 3, ",
            "BS, Biological Science, 2, BS",
            "BS, Biological Science, 5, BS",
            "BS, Biological Science, 3.5, BS",
            "BS, Biological Science, , BS"
    })
    void shouldRejectInvalidInput(
            String code,
            String name,
            String duration,
            String prefix) {

        DegreeProgrammeRequest request =
                new DegreeProgrammeRequest(
                        code,
                        name,
                        duration == null
                                ? null
                                : new BigDecimal(duration),
                        prefix
                );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createProgramme(request)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectProgrammeNameExceedingMaximumLength() {

        DegreeProgrammeRequest request =
                new DegreeProgrammeRequest(
                        "BS",
                        "A".repeat(101),
                        BigDecimal.valueOf(3),
                        "BS"
                );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createProgramme(request)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRejectDuplicateCodeOrPrefix(boolean duplicateCode) {

        if (duplicateCode) {

            when(repository.existsByProgrammeCode("BS"))
                    .thenReturn(true);

        } else {

            when(repository.existsByRegistrationPrefix("BS"))
                    .thenReturn(true);
        }

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createProgramme(validRequest())
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .saveAndFlush(any(DegreeProgramme.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "uq_degree_programme_code",
            "uq_registration_prefix"
    })
    void shouldHandleDatabaseUniquenessConflict(
            String constraintName) {

        ConstraintViolationException violation =
                mock(ConstraintViolationException.class);

        when(violation.getConstraintName())
                .thenReturn(constraintName);

        when(repository.saveAndFlush(any(DegreeProgramme.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "Duplicate value",
                        violation
                ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createProgramme(validRequest())
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }

    @Test
    void shouldRetrieveAllProgrammes() {

        when(repository.findAll())
                .thenReturn(List.of(existingProgramme()));

        List<DegreeProgrammeResponse> response =
                service.getProgrammes(null);

        assertEquals(1, response.size());
        assertEquals(
                "BS",
                response.getFirst().programmeCode()
        );
    }

    @Test
    void shouldSearchProgrammes() {

        when(repository
                .findByProgrammeCodeContainingIgnoreCaseOrProgrammeNameContainingIgnoreCase(
                        "biological",
                        "biological"
                ))
                .thenReturn(List.of(existingProgramme()));

        List<DegreeProgrammeResponse> response =
                service.getProgrammes(" biological ");

        assertEquals(1, response.size());
        assertEquals(
                "BS",
                response.getFirst().programmeCode()
        );
    }

    @Test
    void shouldRetrieveProgrammeById() {

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingProgramme()));

        DegreeProgrammeResponse response =
                service.getProgramme(1L);

        assertEquals("BS", response.programmeCode());
    }

    @Test
    void shouldUpdateExistingProgramme() {

        DegreeProgramme programme = existingProgramme();

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(programme));

        when(repository.saveAndFlush(any(DegreeProgramme.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        DegreeProgrammeRequest request =
                new DegreeProgrammeRequest(
                        "BS",
                        "Biological Science Honours",
                        BigDecimal.valueOf(4),
                        "BS"
                );

        DegreeProgrammeResponse response =
                service.updateProgramme(1L, request);

        assertEquals(
                "Biological Science Honours",
                response.programmeName()
        );

        assertEquals(
                Short.valueOf((short) 4),
                response.durationYears()
        );

        verify(repository)
                .existsByProgrammeCodeAndIdNot("BS", 1L);

        verify(repository)
                .existsByRegistrationPrefixAndIdNot("BS", 1L);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRejectDuplicateValuesDuringUpdate(
            boolean duplicateCode) {

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(existingProgramme()));

        if (duplicateCode) {

            when(repository.existsByProgrammeCodeAndIdNot("BS", 1L))
                    .thenReturn(true);

        } else {

            when(repository.existsByRegistrationPrefixAndIdNot("BS", 1L))
                    .thenReturn(true);
        }

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateProgramme(1L, validRequest())
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .saveAndFlush(any(DegreeProgramme.class));
    }

    @Test
    void shouldDeleteExistingProgramme() {

        DegreeProgramme programme = existingProgramme();

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(programme));

        service.deleteProgramme(1L);

        verify(repository).delete(programme);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "GET",
            "UPDATE",
            "DELETE"
    })
    void shouldRejectNonexistentProgramme(String operation) {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> {
                    switch (operation) {

                        case "GET" ->
                                service.getProgramme(99L);

                        case "UPDATE" ->
                                service.updateProgramme(
                                        99L,
                                        validRequest()
                                );

                        case "DELETE" ->
                                service.deleteProgramme(99L);
                    }
                }
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );
    }

    @Test
    void shouldRejectProgrammeUpdateWhenStudentsExist() {

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(existingProgramme()));

        when(studentRepository.existsByDegreeProgramme_Id(1L))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateProgramme(
                        1L,
                        validRequest()
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .saveAndFlush(any(DegreeProgramme.class));
    }

    @Test
    void shouldRejectProgrammeDeletionWhenStudentsExist() {

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(existingProgramme()));

        when(studentRepository.existsByDegreeProgramme_Id(1L))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.deleteProgramme(1L)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .delete(any(DegreeProgramme.class));
    }
}
