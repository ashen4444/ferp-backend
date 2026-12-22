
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
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentImportValidationServiceTest {

    @Mock
    private StudentDataValidator dataValidator;

    @Mock
    private DegreeProgrammeRepository programmeRepository;

    @Mock
    private StudentRepository studentRepository;

    @InjectMocks
    private StudentImportValidationService service;

    private static final Long PROGRAMME_ID = 1L;
    private static final String INTAKE = "2021/2022";

    private DegreeProgramme programme() {

        DegreeProgramme programme = new DegreeProgramme();

        programme.setProgrammeCode("BS");
        programme.setProgrammeName("Biological Science");
        programme.setRegistrationPrefix("BS");
        programme.setDurationYears((short) 3);

        return programme;
    }

    private void mockProgramme() {

        when(programmeRepository.findById(PROGRAMME_ID))
                .thenReturn(Optional.of(programme()));
    }

    private StudentImportRow student(
            String registration,
            String email,
            String phone) {

        return new StudentImportRow(
                registration,
                "A. B. Fernando",
                "Amal Bandara Fernando",
                email,
                phone
        );
    }

    private StudentCsvParser.CsvParseResult parsed(
            StudentImportRow... students) {

        List<StudentCsvParser.CsvStudentRow> rows =
                new ArrayList<>();

        for (int i = 0; i < students.length; i++) {

            rows.add(new StudentCsvParser.CsvStudentRow(
                    i + 1,
                    students[i]
            ));
        }

        return new StudentCsvParser.CsvParseResult(
                rows,
                List.of()
        );
    }

    @Test
    void shouldValidateUsingThreeBatchDatabaseQueries() {

        mockProgramme();

        var result = service.validateParsedRows(
                parsed(
                        student(
                                "BS/2021/080",
                                "student80@stu.kln.ac.lk",
                                "0773000080"
                        ),
                        student(
                                "BS/2021/081",
                                "student81@stu.kln.ac.lk",
                                "0773000081"
                        )
                ),
                PROGRAMME_ID,
                INTAKE
        );

        assertTrue(result.valid());
        assertEquals(2, result.rows().size());

        verify(studentRepository).findExistingRegistrationNumbers(
                Set.of("BS/2021/080", "BS/2021/081")
        );

        verify(studentRepository).findExistingUniversityEmails(
                Set.of(
                        "student80@stu.kln.ac.lk",
                        "student81@stu.kln.ac.lk"
                )
        );

        verify(studentRepository).findExistingPhoneNumbers(
                Set.of("0773000080", "0773000081")
        );

        verifyNoMoreInteractions(studentRepository);
    }

    @Test
    void shouldDetectDuplicatesWithinUploadedFile() {

        mockProgramme();

        var result = service.validateParsedRows(
                parsed(
                        student(
                                "BS/2021/080",
                                "duplicate@stu.kln.ac.lk",
                                "0773000080"
                        ),
                        student(
                                "BS/2021/080",
                                "duplicate@stu.kln.ac.lk",
                                "0773000080"
                        )
                ),
                PROGRAMME_ID,
                INTAKE
        );

        assertFalse(result.valid());

        assertEquals(2, result.rows().size());

        for (var row : result.rows()) {

            assertTrue(row.errors().stream().anyMatch(
                    error -> error.contains(
                            "Duplicate Registration number"
                    )
            ));

            assertTrue(row.errors().stream().anyMatch(
                    error -> error.contains(
                            "Duplicate University email"
                    )
            ));

            assertTrue(row.errors().stream().anyMatch(
                    error -> error.contains(
                            "Duplicate Phone number"
                    )
            ));
        }
    }

    @Test
    void shouldDetectExistingDatabaseRecords() {

        mockProgramme();

        when(studentRepository.findExistingRegistrationNumbers(
                anyCollection()
        )).thenReturn(List.of("BS/2021/080"));

        when(studentRepository.findExistingUniversityEmails(
                anyCollection()
        )).thenReturn(List.of("student80@stu.kln.ac.lk"));

        when(studentRepository.findExistingPhoneNumbers(
                anyCollection()
        )).thenReturn(List.of("0773000080"));

        var result = service.validateParsedRows(
                parsed(
                        student(
                                "BS/2021/080",
                                "student80@stu.kln.ac.lk",
                                "0773000080"
                        )
                ),
                PROGRAMME_ID,
                INTAKE
        );

        assertFalse(result.valid());

        assertEquals(
                3,
                result.rows().getFirst().errors().size()
        );
    }

    @Test
    void shouldPreserveStudentValidationErrors() {

        mockProgramme();

        StudentImportRow row = student(
                "BS/2021/080",
                "student80@stu.kln.ac.lk",
                "0773000080"
        );

        when(dataValidator.validate(
                eq(row),
                any(DegreeProgramme.class),
                eq(INTAKE)
        )).thenReturn(List.of("Invalid phone number"));

        var result = service.validateParsedRows(
                parsed(row),
                PROGRAMME_ID,
                INTAKE
        );

        assertFalse(result.valid());

        assertTrue(
                result.rows().getFirst().errors()
                        .contains("Invalid phone number")
        );
    }

    @Test
    void shouldPreserveFileStructureErrors() {

        mockProgramme();

        var fileError = new StudentCsvParser.CsvRowError(
                2,
                "Expected 5 columns but found 4"
        );

        var result = service.validateParsedRows(
                new StudentCsvParser.CsvParseResult(
                        List.of(),
                        List.of(fileError)
                ),
                PROGRAMME_ID,
                INTAKE
        );

        assertFalse(result.valid());
        assertEquals(1, result.fileErrors().size());

        verifyNoInteractions(
                dataValidator,
                studentRepository
        );
    }

    @Test
    void shouldRejectEmptyStudentData() {

        mockProgramme();

        var result = service.validateParsedRows(
                parsed(),
                PROGRAMME_ID,
                INTAKE
        );

        assertFalse(result.valid());
        assertTrue(result.rows().isEmpty());
    }

    @Test
    void shouldRejectMissingProgrammeId() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.validateParsedRows(
                        parsed(),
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
                studentRepository
        );
    }

    @Test
    void shouldRejectNonexistentProgramme() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.validateParsedRows(
                        parsed(),
                        99L,
                        INTAKE
                )
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verifyNoInteractions(studentRepository);
    }
}
