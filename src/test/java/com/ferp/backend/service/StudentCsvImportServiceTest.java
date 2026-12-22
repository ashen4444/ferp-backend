package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.repository.DegreeProgrammeRepository;
import com.ferp.backend.repository.StudentRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentCsvImportServiceTest {

    @Mock
    private StudentFileValidationService validationService;

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private DegreeProgrammeRepository programmeRepository;

    @InjectMocks
    private StudentImportService importService;

    private static final Long PROGRAMME_ID = 1L;
    private static final String INTAKE = "2021/2022";

    private final MockMultipartFile file =
            new MockMultipartFile(
                    "file",
                    "students.csv",
                    "text/csv",
                    new byte[]{1}
            );

    private DegreeProgramme programme() {

        DegreeProgramme programme = new DegreeProgramme();

        programme.setProgrammeCode("BS");
        programme.setProgrammeName("Biological Science");
        programme.setRegistrationPrefix("BS");
        programme.setDurationYears((short) 3);

        return programme;
    }

    private void mockExistingProgramme() {

        when(programmeRepository.findByIdForUpdate(PROGRAMME_ID))
                .thenReturn(Optional.of(programme()));
    }

    private StudentImportValidationService.StudentImportPreview
    validPreview() {

        StudentImportRow student = new StudentImportRow(
                "BS/2021/078",
                "A. B. Fernando",
                "Amal Bandara Fernando",
                "student1@stu.kln.ac.lk",
                "0771234567"
        );

        var previewRow =
                new StudentImportValidationService.StudentPreviewRow(
                        1,
                        student,
                        List.of()
                );

        return new StudentImportValidationService.StudentImportPreview(
                List.of(previewRow),
                List.of(),
                true
        );
    }

    @Test
    void shouldInsertValidatedStudents() throws IOException {

        mockExistingProgramme();

        when(validationService.validateFile(
                file,
                PROGRAMME_ID,
                INTAKE
        )).thenReturn(validPreview());

        var result = importService.confirmImport(
                file,
                PROGRAMME_ID,
                INTAKE
        );

        assertEquals(1, result.insertedCount());

        assertEquals(
                "Biological Science",
                result.degreeProgrammeName()
        );

        assertEquals(
                INTAKE,
                result.intakeAcademicYear()
        );

        verify(programmeRepository)
                .findByIdForUpdate(PROGRAMME_ID);

        verify(validationService)
                .validateFile(
                        file,
                        PROGRAMME_ID,
                        INTAKE
                );

        verify(studentRepository)
                .saveAllAndFlush(anyList());
    }

    @Test
    void shouldRejectInvalidFileWithoutSaving()
            throws IOException {

        mockExistingProgramme();

        var invalidPreview =
                new StudentImportValidationService.StudentImportPreview(
                        List.of(),
                        List.of(),
                        false
                );

        when(validationService.validateFile(
                file,
                PROGRAMME_ID,
                INTAKE
        )).thenReturn(invalidPreview);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> importService.confirmImport(
                        file,
                        PROGRAMME_ID,
                        INTAKE
                )
        );

        assertEquals(
                HttpStatus.UNPROCESSABLE_ENTITY,
                exception.getStatusCode()
        );

        verifyNoInteractions(studentRepository);
    }

    @Test
    void shouldRejectMissingProgrammeId() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> importService.confirmImport(
                        file,
                        null,
                        INTAKE
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                programmeRepository,
                validationService,
                studentRepository
        );
    }

    @Test
    void shouldRejectNonexistentProgramme() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> importService.confirmImport(
                        file,
                        99L,
                        INTAKE
                )
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                validationService,
                studentRepository
        );
    }

    @Test
    void shouldHandleDatabaseInsertionConflict()
            throws IOException {

        mockExistingProgramme();

        when(validationService.validateFile(
                file,
                PROGRAMME_ID,
                INTAKE
        )).thenReturn(validPreview());

        when(studentRepository.saveAllAndFlush(anyList()))
                .thenThrow(new DataIntegrityViolationException(
                        "Duplicate student"
                ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> importService.confirmImport(
                        file,
                        PROGRAMME_ID,
                        INTAKE
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(validationService)
                .validateFile(
                        file,
                        PROGRAMME_ID,
                        INTAKE
                );

        verify(studentRepository)
                .saveAllAndFlush(anyList());
    }
}
