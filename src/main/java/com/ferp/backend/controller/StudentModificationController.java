package com.ferp.backend.controller;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.service.StudentModificationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/students")
public class StudentModificationController {

    private final StudentModificationService modificationService;

    public StudentModificationController(StudentModificationService modificationService) {
        this.modificationService = modificationService;
    }

    @PutMapping("/{studentId}")
    public StudentModificationService.StudentModificationResult updateStudent(
            @PathVariable Long studentId,
            @RequestBody ModificationRequest request) {

        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Modification request is required");
        }

        return modificationService.updateStudent(
                studentId,
                request.student(),
                request.degreeProgrammeId(),
                request.intakeAcademicYear()
        );
    }

    public record ModificationRequest(
            StudentImportRow student,
            Long degreeProgrammeId,
            String intakeAcademicYear
    ) {
    }
}
