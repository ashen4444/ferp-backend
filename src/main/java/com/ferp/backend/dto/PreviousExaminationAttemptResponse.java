package com.ferp.backend.dto;

import com.ferp.backend.entity.ExaminationAttempt.AttemptType;
import com.ferp.backend.entity.ExaminationAttempt.AttendanceStatus;
import com.ferp.backend.entity.ExaminationAttempt.MedicalStatus;
import com.ferp.backend.entity.ExaminationAttempt.PublicationStatus;
import com.ferp.backend.entity.ExaminationAttempt.WithheldStatus;

import java.math.BigDecimal;

public record PreviousExaminationAttemptResponse(
        String moduleCode,
        String examinationAcademicYear,
        Short semester,
        Short attemptNumber,
        AttemptType attemptType,
        AttendanceStatus attendanceStatus,
        MedicalStatus medicalStatus,
        WithheldStatus withheldStatus,
        BigDecimal marks,
        String calculatedGrade,
        String officialGrade,
        PublicationStatus publicationStatus
) { }
