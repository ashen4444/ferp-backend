package com.ferp.backend.controller;

import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.dto.StudentModuleCorrectionRequest;
import com.ferp.backend.service.StudentRegistrationCorrectionService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/student-annual-registrations/{annualId}/modules")
public class StudentRegistrationCorrectionController {

    private final StudentRegistrationCorrectionService service;

    public StudentRegistrationCorrectionController(StudentRegistrationCorrectionService service) {
        this.service = service;
    }

    @PatchMapping("/{registrationId}")
    public StudentAnnualRegistrationResponse correct(
            @PathVariable Long annualId,
            @PathVariable Long registrationId,
            @RequestBody StudentModuleCorrectionRequest request,
            Authentication authentication) {
        return service.correct(annualId, registrationId, request, authentication.getName());
    }

    @DeleteMapping("/{registrationId}")
    public ResponseEntity<Void> remove(
            @PathVariable Long annualId,
            @PathVariable Long registrationId,
            Authentication authentication) {
        service.remove(annualId, registrationId, authentication.getName());
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleException(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null
                        ? "Request failed" : error.getReason()));
    }
}
