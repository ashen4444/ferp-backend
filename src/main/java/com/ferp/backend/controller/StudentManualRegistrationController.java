package com.ferp.backend.controller;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.service.StudentManualRegistrationService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/students")
public class StudentManualRegistrationController {

    private final StudentManualRegistrationService registrationService;

    public StudentManualRegistrationController(
            StudentManualRegistrationService registrationService) {

        this.registrationService = registrationService;
    }

    @PostMapping
    public ResponseEntity<StudentManualRegistrationService.StudentRegistrationResult>
    registerStudent(
            @RequestBody ManualRegistrationRequest request) {

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Registration request is required"
            );
        }

        StudentManualRegistrationService.StudentRegistrationResult result =
                registrationService.registerStudent(
                        request.student(),
                        request.degreeProgrammeId(),
                        request.intakeAcademicYear()
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(result);
    }

    public record ManualRegistrationRequest(
            StudentImportRow student,
            Long degreeProgrammeId,
            String intakeAcademicYear
    ) {
    }
}

