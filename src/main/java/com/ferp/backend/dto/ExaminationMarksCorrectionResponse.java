package com.ferp.backend.dto;

import com.ferp.backend.entity.ExaminationAttempt;

import java.math.BigDecimal;
import java.time.Instant;

public record ExaminationMarksCorrectionResponse(
        Long sessionId,
        String registrationNumber,
        BigDecimal previousMarks,
        String previousOfficialGrade,
        BigDecimal correctedMarks,
        String correctedCalculatedGrade,
        String correctedOfficialGrade,
        boolean changed,
        ExaminationAttempt.PublicationStatus publicationStatus,
        String updatedBy,
        Instant updatedAt
) { }
