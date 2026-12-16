package com.ferp.backend.dto;

import java.time.Instant;

public record DegreeProgrammeResponse(
        Long id,
        String programmeCode,
        String programmeName,
        Short durationYears,
        String registrationPrefix,
        Instant createdAt,
        Instant updatedAt
) {
}