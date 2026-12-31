package com.ferp.backend.controller;

import com.ferp.backend.dto.CreateExaminationSessionRequest;
import com.ferp.backend.dto.ExaminationAttendanceRequest;
import com.ferp.backend.dto.ExaminationCandidatesResponse;
import com.ferp.backend.dto.ExaminationSessionResponse;
import com.ferp.backend.service.ExaminationAttendanceService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.Map;

@RestController
@RequestMapping("/api/examination-attendance/sessions")
public class ExaminationAttendanceController {

    private final ExaminationAttendanceService service;

    public ExaminationAttendanceController(ExaminationAttendanceService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ExaminationSessionResponse> createOrReuse(
            @RequestBody CreateExaminationSessionRequest request, Authentication authentication) {
        ExaminationSessionResponse response = service.createOrReuseSession(request, authentication.getName());
        return ResponseEntity.status(HttpStatus.OK)
                .location(URI.create("/api/examination-attendance/sessions/" + response.id()))
                .body(response);
    }

    @GetMapping("/{sessionId}")
    public ExaminationSessionResponse getSession(@PathVariable Long sessionId) {
        return service.getSession(sessionId);
    }

    @GetMapping
    public ExaminationSessionResponse findSession(@RequestParam String moduleCode,
            @RequestParam String examinationAcademicYear) {
        return service.findSession(moduleCode, examinationAcademicYear);
    }

    @GetMapping("/{sessionId}/candidates")
    public ExaminationCandidatesResponse getCandidates(@PathVariable Long sessionId) {
        return service.getCandidates(sessionId);
    }

    @PutMapping("/{sessionId}/attendance")
    public ExaminationCandidatesResponse recordAttendance(@PathVariable Long sessionId,
            @RequestBody ExaminationAttendanceRequest request, Authentication authentication) {
        return service.recordAttendance(sessionId, request, authentication.getName());
    }

    @PostMapping("/{sessionId}/complete")
    public ExaminationSessionResponse complete(@PathVariable Long sessionId,
            Authentication authentication) {
        return service.completeAttendance(sessionId, authentication.getName());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleException(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null
                        ? "Request failed" : error.getReason()));
    }
}
