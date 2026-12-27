package com.ferp.backend.dto;

import java.math.BigDecimal;
import java.util.List;

public record StudentAnnualRegistrationRequest(
        String registrationNumber,
        String academicYear,
        BigDecimal academicLevel,
        List<ModuleSelection> modules
) {
    public record ModuleSelection(String moduleCode, String registrationCategory) {
    }
}
