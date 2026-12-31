package com.ferp.backend.dto;

public record ExaminationMarksSaveResponse(
        Long sessionId,
        int savedCount,
        String publicationStatus
) { }
