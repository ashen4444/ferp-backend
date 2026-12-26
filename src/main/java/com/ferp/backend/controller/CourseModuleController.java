package com.ferp.backend.controller;

import com.ferp.backend.dto.CourseModuleRequest;
import com.ferp.backend.dto.CourseModuleResponse;
import com.ferp.backend.service.CourseModuleService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/course-modules")
public class CourseModuleController {

    private final CourseModuleService service;

    public CourseModuleController(CourseModuleService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<CourseModuleResponse> createModule(
            @RequestBody CourseModuleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createModule(request));
    }

    @GetMapping
    public ResponseEntity<List<CourseModuleResponse>> getModules(
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok(service.getModules(search));
    }

    @GetMapping("/{moduleId}")
    public ResponseEntity<CourseModuleResponse> getModule(
            @PathVariable Long moduleId) {
        return ResponseEntity.ok(service.getModule(moduleId));
    }

    @PutMapping("/{moduleId}")
    public ResponseEntity<CourseModuleResponse> updateModule(
            @PathVariable Long moduleId,
            @RequestBody CourseModuleRequest request) {
        return ResponseEntity.ok(service.updateModule(moduleId, request));
    }

    @DeleteMapping("/{moduleId}")
    public ResponseEntity<Void> deleteModule(@PathVariable Long moduleId) {
        service.deleteModule(moduleId);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleException(
            ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode())
                .body(Map.of("message", exception.getReason() != null
                        ? exception.getReason() : "Request failed"));
    }
}
