
package com.ferp.backend.controller;

import com.ferp.backend.dto.DegreeProgrammeRequest;
import com.ferp.backend.dto.DegreeProgrammeResponse;
import com.ferp.backend.service.DegreeProgrammeService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/degree-programmes")
public class DegreeProgrammeController {

    private final DegreeProgrammeService service;

    public DegreeProgrammeController(
            DegreeProgrammeService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<DegreeProgrammeResponse> createProgramme(
            @RequestBody DegreeProgrammeRequest request) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(service.createProgramme(request));
    }

    @GetMapping
    public ResponseEntity<List<DegreeProgrammeResponse>> getProgrammes(
            @RequestParam(required = false) String search) {

        return ResponseEntity.ok(
                service.getProgrammes(search));
    }

    @GetMapping("/{id}")
    public ResponseEntity<DegreeProgrammeResponse> getProgramme(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                service.getProgramme(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<DegreeProgrammeResponse> updateProgramme(
            @PathVariable Long id,
            @RequestBody DegreeProgrammeRequest request) {

        return ResponseEntity.ok(
                service.updateProgramme(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProgramme(
            @PathVariable Long id) {

        service.deleteProgramme(id);

        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleException(
            ResponseStatusException exception) {

        return ResponseEntity
                .status(exception.getStatusCode())
                .body(Map.of(
                        "message",
                        exception.getReason() != null
                                ? exception.getReason()
                                : "Request failed"
                ));
    }
}

