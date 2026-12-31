package com.ferp.backend.dto;

import java.math.BigDecimal;
import java.util.List;

public record ExaminationMarksPreviewResponse(
        Long sessionId,
        boolean canSave,
        List<Row> rows,
        List<MissingCandidate> missingPresentCandidates
) {
    public enum ValidationStatus { VALID, INVALID }

    public record Row(
            int rowNumber,
            String registrationNumber,
            String studentName,
            String enteredMarks,
            BigDecimal marks,
            String calculatedGrade,
            String officialGrade,
            ValidationStatus validationStatus,
            List<String> errors
    ) { }

    public record MissingCandidate(
            String registrationNumber,
            String studentName,
            boolean blocksSave,
            String message
    ) { }
}
