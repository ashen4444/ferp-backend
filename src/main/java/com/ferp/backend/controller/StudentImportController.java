package com.ferp.backend.controller;

import com.ferp.backend.service.StudentImportService;
import com.ferp.backend.service.StudentFileValidationService;
import com.ferp.backend.service.StudentImportValidationService;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/api/students/import")
public class StudentImportController {

    private final StudentFileValidationService validationService;
    private final StudentImportService importService;

    public StudentImportController(
            StudentFileValidationService validationService,
            StudentImportService importService) {

        this.validationService = validationService;
        this.importService = importService;
    }

    @PostMapping(
            value = "/preview",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<StudentImportValidationService.StudentImportPreview>
    previewFile(
            @RequestPart("file") MultipartFile file,
            @RequestParam("degreeProgrammeId") Long degreeProgrammeId,
            @RequestParam("intakeAcademicYear") String intakeAcademicYear) {

        try {
            return ResponseEntity.ok(
                    validationService.validateFile(
                            file,
                            degreeProgrammeId,
                            intakeAcademicYear
                    )
            );
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Uploaded file could not be read",
                    exception
            );
        }
    }

    @PostMapping(
            value = "/confirm",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<StudentImportService.StudentImportResult>
    confirmFile(
            @RequestPart("file") MultipartFile file,
            @RequestParam("degreeProgrammeId") Long degreeProgrammeId,
            @RequestParam("intakeAcademicYear") String intakeAcademicYear) {

        try {
            return ResponseEntity.ok(
                    importService.confirmImport(
                            file,
                            degreeProgrammeId,
                            intakeAcademicYear
                    )
            );
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "CSV file could not be read",
                    exception
            );
        }
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleException(
            ResponseStatusException exception) {

        return ResponseEntity
                .status(exception.getStatusCode())
                .body(Map.of(
                        "message",
                        exception.getReason() != null
                                ? exception.getReason()
                                : "Request failed"
                ));
    }
}
