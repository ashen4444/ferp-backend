package com.ferp.backend.controller;

import com.ferp.backend.dto.ExaminationMarksPreviewResponse;
import com.ferp.backend.dto.ExaminationMarksRowsRequest;
import com.ferp.backend.dto.ExaminationMarksSaveResponse;
import com.ferp.backend.exception.ExaminationMarksValidationException;
import com.ferp.backend.service.ExaminationMarksImportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/examination-results/sessions/{sessionId}")
public class ExaminationMarksImportController {

    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private final ExaminationMarksImportService service;

    public ExaminationMarksImportController(ExaminationMarksImportService service) {
        this.service = service;
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> template(@PathVariable Long sessionId, Authentication authentication) {
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=examination-marks-template.xlsx")
                .body(service.template(sessionId, authentication.getName()));
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ExaminationMarksPreviewResponse preview(@PathVariable Long sessionId,
            @RequestPart("file") MultipartFile file, Authentication authentication) {
        return service.preview(sessionId, file, authentication.getName());
    }

    @PostMapping(value = "/validate", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ExaminationMarksPreviewResponse validate(@PathVariable Long sessionId,
            @RequestBody ExaminationMarksRowsRequest request, Authentication authentication) {
        return service.validateEdited(sessionId, request, authentication.getName());
    }

    @PostMapping(value = "/save", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ExaminationMarksSaveResponse save(@PathVariable Long sessionId,
            @RequestBody ExaminationMarksRowsRequest request, Authentication authentication) {
        return service.save(sessionId, request, authentication.getName());
    }

    @ExceptionHandler(ExaminationMarksValidationException.class)
    public ResponseEntity<ExaminationMarksPreviewResponse> handleValidation(
            ExaminationMarksValidationException error) {
        return ResponseEntity.status(error.getStatus()).body(error.getPreview());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null
                        ? "Request failed" : error.getReason()));
    }
}
