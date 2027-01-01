package com.ferp.backend.controller;

import com.ferp.backend.dto.ExaminationPublicationConfirmationResponse;
import com.ferp.backend.dto.ExaminationPublicationReviewResponse;
import com.ferp.backend.service.ExaminationResultPublicationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/examination-results/sessions/{sessionId}")
public class ExaminationResultPublicationController {

    private final ExaminationResultPublicationService service;

    public ExaminationResultPublicationController(ExaminationResultPublicationService service) {
        this.service = service;
    }

    @GetMapping("/publication-preview")
    public ExaminationPublicationReviewResponse preview(@PathVariable Long sessionId,
            Authentication authentication) {
        return service.preview(sessionId, authentication.getName());
    }

    @PostMapping("/publish")
    public ExaminationPublicationConfirmationResponse publish(@PathVariable Long sessionId,
            Authentication authentication) {
        return service.publish(sessionId, authentication.getName());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null
                        ? "Request failed" : error.getReason()));
    }
}
