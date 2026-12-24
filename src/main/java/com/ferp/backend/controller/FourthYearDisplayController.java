package com.ferp.backend.controller;

import com.ferp.backend.service.FourthYearDisplayService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/students")
public class FourthYearDisplayController {

    private final FourthYearDisplayService displayService;

    public FourthYearDisplayController(FourthYearDisplayService displayService) {
        this.displayService = displayService;
    }

    @PatchMapping("/{studentId}/fourth-year-display")
    public FourthYearDisplayService.FourthYearDisplayResult updateDisplay(
            @PathVariable Long studentId,
            @RequestBody DisplayRequest request) {
        if (request == null || !(request.enabled() instanceof Boolean enabled)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enabled must be a Boolean value");
        }
        return displayService.updateDisplay(studentId, enabled);
    }

    public record DisplayRequest(Object enabled) {
    }
}
