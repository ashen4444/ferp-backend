package com.ferp.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

@Service
public class StudentCsvValidationService {

    private final StudentCsvParser csvParser;
    private final StudentImportValidationService sharedValidationService;

    public StudentCsvValidationService(
            StudentCsvParser csvParser,
            StudentImportValidationService sharedValidationService) {

        this.csvParser = csvParser;
        this.sharedValidationService = sharedValidationService;
    }

    public StudentCsvPreview validateCsv(
            MultipartFile file,
            Long degreeProgrammeId,
            String intakeAcademicYear) throws IOException {

        // Check that the selected degree programme ID is provided.

        if (degreeProgrammeId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Degree programme is required"
            );
        }

        // Parse the uploaded CSV file.

        StudentCsvParser.CsvParseResult parsed;

        try {
            parsed = csvParser.parse(file);

        } catch (IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage(),
                    exception
            );
        }

        // Apply the shared student validation rules.
        // This includes student data validation,
        // degree programme validation,
        // duplicate detection within the file,
        // and duplicate detection against PostgreSQL.

        StudentImportValidationService.StudentImportPreview
                sharedPreview =
                sharedValidationService.validateParsedRows(
                        parsed,
                        degreeProgrammeId,
                        intakeAcademicYear
                );

        // Convert the shared validation result into
        // the existing CSV preview response structure.

        List<StudentPreviewRow> rows =
                sharedPreview.rows()
                        .stream()
                        .map(row -> new StudentPreviewRow(
                                row.rowNumber(),
                                row.student(),
                                row.errors()
                        ))
                        .toList();

        return new StudentCsvPreview(
                rows,
                sharedPreview.fileErrors(),
                sharedPreview.valid()
        );
    }

    public record StudentPreviewRow(
            long rowNumber,
            com.ferp.backend.dto.StudentImportRow student,
            List<String> errors
    ) {
    }

    public record StudentCsvPreview(
            List<StudentPreviewRow> rows,
            List<StudentCsvParser.CsvRowError> csvErrors,
            boolean valid
    ) {
    }
}
