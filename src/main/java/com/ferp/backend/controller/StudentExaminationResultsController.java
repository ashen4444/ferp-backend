package com.ferp.backend.controller;

import com.ferp.backend.dto.StudentExaminationResultsResponse;
import com.ferp.backend.service.StudentExaminationResultsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
public class StudentExaminationResultsController {

    private final StudentExaminationResultsService service;

    public StudentExaminationResultsController(StudentExaminationResultsService service) {
        this.service = service;
    }

    @GetMapping("/api/student/examination-results")
    public StudentExaminationResultsResponse getOwnResults(Authentication authentication,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer semester) {
        return service.getOwnResults(authentication.getName(), year, semester);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null ? "Request failed" : error.getReason()));
    }
}
