package com.ferp.backend.dto;

import java.math.BigDecimal;

public record ExaminationMarksCorrectionPreviewRequest(
        String registrationNumber,
        BigDecimal proposedMarks
) { }
