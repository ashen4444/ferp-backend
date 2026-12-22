
package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentCsvValidationServiceTest {

    @Mock
    private StudentCsvParser csvParser;

    @Mock
    private StudentImportValidationService sharedValidationService;

    @InjectMocks
    private StudentCsvValidationService service;

    private static final Long PROGRAMME_ID = 1L;
    private static final String INTAKE = "2021/2022";

    private final MockMultipartFile file = new MockMultipartFile(
            "file",
            "students.csv",
            "text/csv",
            new byte[]{1}
    );

    private StudentImportRow student() {
        return new StudentImportRow(
                "BS/2021/078",
                "A. B. Fernando",
                "Amal Bandara Fernando",
                "student1@stu.kln.ac.lk",
                "0771234567"
        );
    }

    private StudentCsvParser.CsvParseResult parsedFile() {
        return new StudentCsvParser.CsvParseResult(
                List.of(
                        new StudentCsvParser.CsvStudentRow(
                                1,
                                student()
                        )
                ),
                List.of()
        );
    }

    @Test
    void shouldDelegateCsvValidationToSharedService()
            throws IOException {

        var parsed = parsedFile();

        var preview =
                new StudentImportValidationService.StudentImportPreview(
                        List.of(
                                new StudentImportValidationService.StudentPreviewRow(
                                        1,
                                        student(),
                                        List.of()
                                )
                        ),
                        List.of(),
                        true
                );

        when(csvParser.parse(file)).thenReturn(parsed);

        when(sharedValidationService.validateParsedRows(
                parsed,
                PROGRAMME_ID,
                INTAKE
        )).thenReturn(preview);

        var result = service.validateCsv(
                file,
                PROGRAMME_ID,
                INTAKE
        );

        assertTrue(result.valid());
        assertEquals(1, result.rows().size());
        assertTrue(result.csvErrors().isEmpty());

        assertEquals(
                "BS/2021/078",
                result.rows().getFirst()
                        .student().registrationNumber()
        );

        verify(csvParser).parse(file);

        verify(sharedValidationService).validateParsedRows(
                parsed,
                PROGRAMME_ID,
                INTAKE
        );
    }

    @Test
    void shouldPreserveSharedValidationErrors()
            throws IOException {

        var parsed = parsedFile();

        var preview =
                new StudentImportValidationService.StudentImportPreview(
                        List.of(
                                new StudentImportValidationService.StudentPreviewRow(
                                        1,
                                        student(),
                                        List.of("Invalid phone number")
                                )
                        ),
                        List.of(),
                        false
                );

        when(csvParser.parse(file)).thenReturn(parsed);

        when(sharedValidationService.validateParsedRows(
                parsed,
                PROGRAMME_ID,
                INTAKE
        )).thenReturn(preview);

        var result = service.validateCsv(
                file,
                PROGRAMME_ID,
                INTAKE
        );

        assertFalse(result.valid());

        assertEquals(
                List.of("Invalid phone number"),
                result.rows().getFirst().errors()
        );
    }

    @Test
    void shouldPreserveCsvStructureErrors()
            throws IOException {

        var csvError = new StudentCsvParser.CsvRowError(
                2,
                "Expected 5 columns but found 4"
        );

        var parsed = new StudentCsvParser.CsvParseResult(
                List.of(),
                List.of(csvError)
        );

        var preview =
                new StudentImportValidationService.StudentImportPreview(
                        List.of(),
                        List.of(csvError),
                        false
                );

        when(csvParser.parse(file)).thenReturn(parsed);

        when(sharedValidationService.validateParsedRows(
                parsed,
                PROGRAMME_ID,
                INTAKE
        )).thenReturn(preview);

        var result = service.validateCsv(
                file,
                PROGRAMME_ID,
                INTAKE
        );

        assertFalse(result.valid());
        assertEquals(1, result.csvErrors().size());
        assertEquals(2, result.csvErrors().getFirst().rowNumber());
    }

    @Test
    void shouldRejectMissingProgrammeId() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.validateCsv(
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
                csvParser,
                sharedValidationService
        );
    }

    @Test
    void shouldRejectInvalidCsvHeaders()
            throws IOException {

        when(csvParser.parse(file))
                .thenThrow(new IllegalArgumentException(
                        "Invalid CSV columns"
                ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.validateCsv(
                        file,
                        PROGRAMME_ID,
                        INTAKE
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(sharedValidationService);
    }

    @Test
    void shouldPropagateSharedValidationErrors()
            throws IOException {

        var parsed = parsedFile();

        when(csvParser.parse(file)).thenReturn(parsed);

        when(sharedValidationService.validateParsedRows(
                parsed,
                PROGRAMME_ID,
                INTAKE
        )).thenThrow(new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Degree programme not found"
        ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.validateCsv(
                        file,
                        PROGRAMME_ID,
                        INTAKE
                )
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );
    }

    @Test
    void shouldPropagateFileReadErrors()
            throws IOException {

        when(csvParser.parse(file))
                .thenThrow(new IOException(
                        "Unable to read file"
                ));

        assertThrows(
                IOException.class,
                () -> service.validateCsv(
                        file,
                        PROGRAMME_ID,
                        INTAKE
                )
        );

        verifyNoInteractions(sharedValidationService);
    }
}
