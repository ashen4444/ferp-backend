
package com.ferp.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

@Service
public class StudentExcelValidationService {

    private final StudentExcelParser excelParser;
    private final StudentImportValidationService sharedValidationService;

    public StudentExcelValidationService(
            StudentExcelParser excelParser,
            StudentImportValidationService sharedValidationService) {

        this.excelParser = excelParser;
        this.sharedValidationService = sharedValidationService;
    }

    public StudentImportValidationService.StudentImportPreview validateExcel(
            MultipartFile file,
            Long degreeProgrammeId,
            String intakeAcademicYear) throws IOException {

        try {
            StudentCsvParser.CsvParseResult parsed =
                    excelParser.parse(file);

            return sharedValidationService.validateParsedRows(
                    parsed,
                    degreeProgrammeId,
                    intakeAcademicYear
            );

        } catch (IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage(),
                    exception
            );
        }
    }
}

