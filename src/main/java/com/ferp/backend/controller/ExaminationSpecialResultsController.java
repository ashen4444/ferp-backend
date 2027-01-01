package com.ferp.backend.controller;

import com.ferp.backend.dto.ExaminationMedicalDecisionRequest;
import com.ferp.backend.dto.ExaminationSpecialResultUpdateResponse;
import com.ferp.backend.dto.ExaminationSpecialResultsResponse;
import com.ferp.backend.dto.ExaminationWithheldDecisionRequest;
import com.ferp.backend.service.ExaminationSpecialResultsService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/examination-special-results/sessions/{sessionId}")
public class ExaminationSpecialResultsController {

    private final ExaminationSpecialResultsService service;

    public ExaminationSpecialResultsController(ExaminationSpecialResultsService service) {
        this.service = service;
    }

    @GetMapping("/candidates")
    public ExaminationSpecialResultsResponse candidates(@PathVariable Long sessionId,
            Authentication authentication) {
        return service.getCandidates(sessionId, authentication.getName());
    }

    @PutMapping(value = "/medical", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ExaminationSpecialResultUpdateResponse medical(@PathVariable Long sessionId,
            @RequestBody ExaminationMedicalDecisionRequest request, Authentication authentication) {
        return service.recordMedical(sessionId, request, authentication.getName());
    }

    @PutMapping(value = "/withheld", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ExaminationSpecialResultUpdateResponse withheld(@PathVariable Long sessionId,
            @RequestBody ExaminationWithheldDecisionRequest request, Authentication authentication) {
        return service.recordWithheld(sessionId, request, authentication.getName());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null ? "Request failed" : error.getReason()));
    }
}
