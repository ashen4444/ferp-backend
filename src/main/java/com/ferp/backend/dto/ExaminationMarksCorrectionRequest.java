package com.ferp.backend.dto;

import java.math.BigDecimal;

public record ExaminationMarksCorrectionRequest(
        String registrationNumber,
        BigDecimal newMarks,
        BigDecimal expectedOldMarks
) { }
