package com.ferp.backend.controller;

import com.ferp.backend.dto.ExaminationMarksCorrectionPreviewRequest;
import com.ferp.backend.dto.ExaminationMarksCorrectionPreviewResponse;
import com.ferp.backend.dto.ExaminationMarksCorrectionRequest;
import com.ferp.backend.dto.ExaminationMarksCorrectionResponse;
import com.ferp.backend.service.ExaminationMarksCorrectionService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/examination-results/sessions/{sessionId}")
public class ExaminationMarksCorrectionController {

    private final ExaminationMarksCorrectionService service;

    public ExaminationMarksCorrectionController(ExaminationMarksCorrectionService service) {
        this.service = service;
    }

    @PostMapping(value = "/marks-correction-preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ExaminationMarksCorrectionPreviewResponse preview(@PathVariable Long sessionId,
            @RequestBody ExaminationMarksCorrectionPreviewRequest request,
            Authentication authentication) {
        return service.preview(sessionId, request, authentication.getName());
    }

    @PatchMapping(value = "/marks-correction", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ExaminationMarksCorrectionResponse correct(@PathVariable Long sessionId,
            @RequestBody ExaminationMarksCorrectionRequest request,
            Authentication authentication) {
        return service.correct(sessionId, request, authentication.getName());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null ? "Request failed" : error.getReason()));
    }
}
