package com.ferp.backend.dto;

public record CreateExaminationSessionRequest(
        String moduleCode,
        String examinationAcademicYear
) { }
