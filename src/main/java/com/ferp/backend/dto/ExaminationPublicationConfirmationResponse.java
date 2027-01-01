package com.ferp.backend.dto;

import java.time.Instant;

public record ExaminationPublicationConfirmationResponse(
        Long sessionId,
        int publishedCount,
        int absentCount,
        String publicationStatus,
        String publishedBy,
        Instant publishedAt
) { }
