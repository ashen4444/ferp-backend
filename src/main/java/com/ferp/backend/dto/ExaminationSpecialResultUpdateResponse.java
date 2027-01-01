package com.ferp.backend.dto;

import java.time.Instant;

public record ExaminationSpecialResultUpdateResponse(
        Long sessionId,
        String registrationNumber,
        String medicalStatus,
        String withheldStatus,
        boolean changed,
        Instant updatedAt
) { }
