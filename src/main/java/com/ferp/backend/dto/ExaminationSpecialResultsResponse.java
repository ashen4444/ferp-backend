package com.ferp.backend.dto;

import com.ferp.backend.entity.ExaminationAttempt;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ExaminationSpecialResultsResponse(
        Long sessionId,
        String moduleCode,
        String moduleName,
        String examinationAcademicYear,
        List<Candidate> candidates
) {
    public record Candidate(
            String registrationNumber,
            String studentName,
            Short attemptNumber,
            ExaminationAttempt.AttemptType attemptType,
            ExaminationAttempt.AttendanceStatus attendanceStatus,
            ExaminationAttempt.MedicalStatus medicalStatus,
            ExaminationAttempt.WithheldStatus withheldStatus,
            ExaminationAttempt.PublicationStatus publicationStatus,
            BigDecimal marks,
            String calculatedGrade,
            String officialGrade,
            Instant updatedAt
    ) { }
}
