package com.ferp.backend.dto;

import java.math.BigDecimal;

public record DegreeProgrammeRequest(
        String programmeCode,
        String programmeName,
        BigDecimal durationYears,
        String registrationPrefix
) {
}
