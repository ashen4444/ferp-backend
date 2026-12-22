
package com.ferp.backend.controller;

import com.ferp.backend.service.StudentRetrievalService;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/students")
public class StudentRetrievalController {

    private final StudentRetrievalService retrievalService;

    public StudentRetrievalController(
            StudentRetrievalService retrievalService) {

        this.retrievalService = retrievalService;
    }

    // Retrieve student records with search,
    // filtering and pagination.

    @GetMapping
    public StudentRetrievalService.StudentPageResponse getStudents(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long degreeProgrammeId,
            @RequestParam(required = false) String intakeAcademicYear,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        return retrievalService.getStudents(
                search,
                degreeProgrammeId,
                intakeAcademicYear,
                page,
                size
        );
    }

    // Retrieve one student using their database ID.

    @GetMapping("/{studentId}")
    public StudentRetrievalService.StudentRecord getStudent(
            @PathVariable Long studentId) {

        return retrievalService.getStudent(studentId);
    }
}
