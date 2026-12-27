package com.ferp.backend.controller;

import com.ferp.backend.dto.StudentAnnualRegistrationRequest;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.service.StudentAnnualRegistrationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/student-annual-registrations")
public class StudentAnnualRegistrationController {

    private final StudentAnnualRegistrationService service;

    public StudentAnnualRegistrationController(StudentAnnualRegistrationService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<StudentAnnualRegistrationResponse> create(
            @RequestBody StudentAnnualRegistrationRequest request,
            Authentication authentication) {
        StudentAnnualRegistrationResponse response = service.create(request,
                authentication.getName());
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create("/api/student-annual-registrations/" + response.id()))
                .body(response);
    }

    @GetMapping("/{id}")
    public StudentAnnualRegistrationResponse getById(@PathVariable Long id) {
        return service.getById(id);
    }

    @GetMapping
    public List<StudentAnnualRegistrationResponse> getByRegistrationNumber(
            @RequestParam String registrationNumber) {
        return service.getByRegistrationNumber(registrationNumber);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleException(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null
                        ? "Request failed" : error.getReason()));
    }
}
