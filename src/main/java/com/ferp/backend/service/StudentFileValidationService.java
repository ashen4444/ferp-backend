
package com.ferp.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

@Service
public class StudentFileValidationService {

    private final StudentCsvValidationService csvValidationService;
    private final StudentExcelValidationService excelValidationService;

    public StudentFileValidationService(
            StudentCsvValidationService csvValidationService,
            StudentExcelValidationService excelValidationService) {

        this.csvValidationService = csvValidationService;
        this.excelValidationService = excelValidationService;
    }

    public StudentImportValidationService.StudentImportPreview validateFile(
            MultipartFile file,
            Long degreeProgrammeId,
            String intakeAcademicYear) throws IOException {

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A non-empty CSV or Excel file is required"
            );
        }

        String filename = file.getOriginalFilename();

        if (filename == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "File name is required"
            );
        }

        String lowerFilename = filename.toLowerCase(Locale.ROOT);

        if (lowerFilename.endsWith(".xlsx")) {
            return excelValidationService.validateExcel(
                    file,
                    degreeProgrammeId,
                    intakeAcademicYear
            );
        }

        if (lowerFilename.endsWith(".csv")) {

            StudentCsvValidationService.StudentCsvPreview csvPreview =
                    csvValidationService.validateCsv(
                            file,
                            degreeProgrammeId,
                            intakeAcademicYear
                    );

            List<StudentImportValidationService.StudentPreviewRow> rows =
                    csvPreview.rows().stream()
                            .map(row ->
                                    new StudentImportValidationService.StudentPreviewRow(
                                            row.rowNumber(),
                                            row.student(),
                                            row.errors()
                                    )
                            )
                            .toList();

            return new StudentImportValidationService.StudentImportPreview(
                    rows,
                    csvPreview.csvErrors(),
                    csvPreview.valid()
            );
        }

        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Only .csv and .xlsx files are supported"
        );
    }
}

