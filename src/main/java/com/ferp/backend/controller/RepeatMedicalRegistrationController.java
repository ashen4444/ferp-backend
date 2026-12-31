package com.ferp.backend.controller;

import com.ferp.backend.dto.PreviousExaminationAttemptResponse;
import com.ferp.backend.dto.RepeatMedicalRegistrationRequest;
import com.ferp.backend.dto.RepeatMedicalRegistrationResponse;
import com.ferp.backend.service.RepeatMedicalRegistrationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/repeat-medical-registrations")
public class RepeatMedicalRegistrationController {

    private final RepeatMedicalRegistrationService service;

    public RepeatMedicalRegistrationController(RepeatMedicalRegistrationService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<List<RepeatMedicalRegistrationResponse>> create(
            @RequestBody RepeatMedicalRegistrationRequest request, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.create(request, authentication.getName()));
    }

    @GetMapping
    public List<RepeatMedicalRegistrationResponse> getByRegistrationNumber(
            @RequestParam String registrationNumber) {
        return service.getByRegistrationNumber(registrationNumber);
    }

    @GetMapping("/previous-attempts")
    public List<PreviousExaminationAttemptResponse> getPreviousAttempts(
            @RequestParam String registrationNumber, @RequestParam String moduleCode) {
        return service.getPreviousAttempts(registrationNumber, moduleCode);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleException(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null
                        ? "Request failed" : error.getReason()));
    }
}
