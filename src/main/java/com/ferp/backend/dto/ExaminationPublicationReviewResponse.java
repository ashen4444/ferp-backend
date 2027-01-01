package com.ferp.backend.dto;

import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationSession;

import java.math.BigDecimal;
import java.util.List;

public record ExaminationPublicationReviewResponse(
        Long sessionId,
        String moduleCode,
        String moduleName,
        String examinationAcademicYear,
        Short semester,
        ExaminationSession.AttendanceStatus attendanceStatus,
        int totalCandidates,
        int presentCandidates,
        int absentCandidates,
        int completeOrdinaryResults,
        int incompletePresentResults,
        int activeWithheldCandidates,
        int completeWithheldResults,
        int medicalApprovedCandidates,
        int medicalRejectedCandidates,
        int alreadyPublishedOrdinaryResults,
        boolean canPublish,
        String publicationState,
        List<Problem> problems,
        List<Result> results
) {
    public record Problem(String registrationNumber, String message) { }

    public record Result(
            String registrationNumber,
            String studentName,
            ExaminationAttempt.AttendanceStatus attendanceStatus,
            ExaminationAttempt.AttemptType attemptType,
            ExaminationAttempt.MedicalStatus medicalStatus,
            ExaminationAttempt.WithheldStatus withheldStatus,
            ExaminationAttempt.PublicationStatus publicationStatus,
            BigDecimal marks,
            String calculatedGrade,
            String officialGrade
    ) { }
}
