package com.ferp.backend.dto;

import com.ferp.backend.entity.ExaminationAttempt;

import java.math.BigDecimal;

public record ExaminationMarksCorrectionPreviewResponse(
        Long sessionId,
        String registrationNumber,
        String moduleCode,
        String moduleName,
        String examinationAcademicYear,
        Short attemptNumber,
        ExaminationAttempt.AttemptType attemptType,
        BigDecimal previousMarks,
        BigDecimal proposedMarks,
        String previousOfficialGrade,
        String proposedCalculatedGrade,
        String proposedOfficialGrade,
        ExaminationAttempt.PublicationStatus publicationStatus,
        ExaminationAttempt.WithheldStatus withheldStatus
) { }
