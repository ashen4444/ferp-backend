package com.ferp.backend.dto;

import java.math.BigDecimal;
import java.util.List;

public record RepeatMedicalRegistrationRequest(
        String registrationNumber,
        String examinationAcademicYear,
        BigDecimal semester,
        List<ModuleSelection> modules
) {
    public record ModuleSelection(String moduleCode, String registrationType) { }
}
