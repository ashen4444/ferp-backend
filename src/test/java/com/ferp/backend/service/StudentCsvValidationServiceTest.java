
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentCsvValidationServiceTest {

    @Mock
    private StudentCsvParser csvParser;

    @Mock
    private StudentDataValidator dataValidator;

    @Mock
    private DegreeProgrammeRepository programmeRepository;

    @Mock
    private StudentRepository studentRepository;

    @InjectMocks
    private StudentCsvValidationService service;

    private static final Long PROGRAMME_ID = 2L;
    private static final String INTAKE = "2021/2022";

    private final MockMultipartFile file = new MockMultipartFile(
            "file",
            "students.csv",
            "text/csv",
            "test".getBytes(StandardCharsets.UTF_8)
    );

    private DegreeProgramme programme() {
        DegreeProgramme programme = new DegreeProgramme();
        programme.setProgrammeCode("BS");
        programme.setRegistrationPrefix("BS");
        programme.setProgrammeName("Biological Science");
        programme.setDurationYears((short) 3);
        return programme;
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

    private void prepareRows(StudentImportRow... students)
            throws IOException {

        when(programmeRepository.findById(PROGRAMME_ID))
                .thenReturn(Optional.of(programme()));

        List<StudentCsvParser.CsvStudentRow> rows =
                new ArrayList<>();

        for (int i = 0; i < students.length; i++) {
            rows.add(new StudentCsvParser.CsvStudentRow(
                    i + 1,
                    students[i]
            ));
        }

        when(csvParser.parse(file))
                .thenReturn(new StudentCsvParser.CsvParseResult(
                        rows,
                        List.of()
                ));
    }

    @Test
    void shouldValidateCsvUsingThreeBatchQueries()
            throws IOException {

        prepareRows(
                student(
                        "BS/2021/078",
                        "student1@stu.kln.ac.lk",
                        "0771234567"
                ),
                student(
                        "BS/2021/079",
                        "student2@stu.kln.ac.lk",
                        "0712345678"
                )
        );

        when(dataValidator.validate(
                any(), any(), eq(INTAKE)))
                .thenReturn(List.of());

        var result = service.validateCsv(
                file, PROGRAMME_ID, INTAKE);

        assertTrue(result.valid());
        assertEquals(2, result.rows().size());

        verify(studentRepository).findExistingRegistrationNumbers(
                Set.of("BS/2021/078", "BS/2021/079")
        );

        verify(studentRepository).findExistingUniversityEmails(
                Set.of(
                        "student1@stu.kln.ac.lk",
                        "student2@stu.kln.ac.lk"
                )
        );

        verify(studentRepository).findExistingPhoneNumbers(
                Set.of("0771234567", "0712345678")
        );

        verifyNoMoreInteractions(studentRepository);
    }

    @Test
    void shouldDetectDuplicatesWithinUploadedCsv()
            throws IOException {

        prepareRows(
                student(
                        "BS/2021/078",
                        "student1@stu.kln.ac.lk",
                        "0771234567"
                ),
                student(
                        "BS/2021/078",
                        "student2@stu.kln.ac.lk",
                        "0712345678"
                ),
                student(
                        "BS/2021/080",
                        "student3@stu.kln.ac.lk",
                        "0771234567"
                )
        );

        when(dataValidator.validate(
                any(), any(), eq(INTAKE)))
                .thenReturn(List.of());

        var result = service.validateCsv(
                file, PROGRAMME_ID, INTAKE);

        assertFalse(result.valid());

        assertTrue(result.rows().get(0).errors()
                .stream().anyMatch(
                        error -> error.contains(
                                "Duplicate Registration number"
                        )
                ));

        assertTrue(result.rows().get(1).errors()
                .stream().anyMatch(
                        error -> error.contains(
                                "Duplicate Registration number"
                        )
                ));

        assertTrue(result.rows().get(0).errors()
                .stream().anyMatch(
                        error -> error.contains(
                                "Duplicate Phone number"
                        )
                ));

        assertTrue(result.rows().get(2).errors()
                .stream().anyMatch(
                        error -> error.contains(
                                "Duplicate Phone number"
                        )
                ));
    }

    @Test
    void shouldDetectExistingDatabaseRecords()
            throws IOException {

        prepareRows(
                student(
                        "BS/2021/078",
                        "student1@stu.kln.ac.lk",
                        "0771234567"
                )
        );

        when(dataValidator.validate(
                any(), any(), eq(INTAKE)))
                .thenReturn(List.of());

        when(studentRepository.findExistingRegistrationNumbers(
                anyCollection()))
                .thenReturn(List.of("BS/2021/078"));

        when(studentRepository.findExistingUniversityEmails(
                anyCollection()))
                .thenReturn(List.of("student1@stu.kln.ac.lk"));

        when(studentRepository.findExistingPhoneNumbers(
                anyCollection()))
                .thenReturn(List.of("0771234567"));

        var result = service.validateCsv(
                file, PROGRAMME_ID, INTAKE);

        assertFalse(result.valid());
        assertEquals(3, result.rows().getFirst().errors().size());
    }

    @Test
    void shouldReturnIndividualStudentValidationErrors()
            throws IOException {

        prepareRows(
                student(
                        "BS/2021/078",
                        "student1@stu.kln.ac.lk",
                        "0771234567"
                )
        );

        when(dataValidator.validate(
                any(), any(), eq(INTAKE)))
                .thenReturn(List.of(
                        "Invalid phone number",
                        "Registration year does not match the selected intake"
                ));

        var result = service.validateCsv(
                file, PROGRAMME_ID, INTAKE);

        assertFalse(result.valid());

        assertEquals(
                2,
                result.rows().getFirst().errors().size()
        );
    }

    @Test
    void shouldReportCsvStructureErrors()
            throws IOException {

        when(programmeRepository.findById(PROGRAMME_ID))
                .thenReturn(Optional.of(programme()));

        when(csvParser.parse(file))
                .thenReturn(new StudentCsvParser.CsvParseResult(
                        List.of(),
                        List.of(new StudentCsvParser.CsvRowError(
                                2,
                                "Expected 5 columns but found 4"
                        ))
                ));

        var result = service.validateCsv(
                file, PROGRAMME_ID, INTAKE);

        assertFalse(result.valid());
        assertEquals(1, result.csvErrors().size());

        verifyNoInteractions(studentRepository);
    }

    @Test
    void shouldRejectMissingProgrammeId() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.validateCsv(file, null, INTAKE)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                programmeRepository,
                csvParser,
                studentRepository
        );
    }

    @Test
    void shouldRejectNonexistentDegreeProgramme() {

        when(programmeRepository.findById(99L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.validateCsv(file, 99L, INTAKE)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verifyNoInteractions(csvParser, studentRepository);
    }

    @Test
    void shouldRejectInvalidCsvHeaders()
            throws IOException {

        when(programmeRepository.findById(PROGRAMME_ID))
                .thenReturn(Optional.of(programme()));

        when(csvParser.parse(file))
                .thenThrow(new IllegalArgumentException(
                        "Invalid CSV columns"
                ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.validateCsv(
                        file, PROGRAMME_ID, INTAKE)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }
}

