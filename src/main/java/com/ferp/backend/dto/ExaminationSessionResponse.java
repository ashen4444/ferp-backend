package com.ferp.backend.dto;

import com.ferp.backend.entity.ExaminationSession.AttendanceStatus;

import java.time.Instant;

public record ExaminationSessionResponse(
        Long id,
        String moduleCode,
        String moduleName,
        String examinationAcademicYear,
        Short semester,
        AttendanceStatus attendanceStatus,
        String attendanceCompletedBy,
        Instant attendanceCompletedAt
) { }
