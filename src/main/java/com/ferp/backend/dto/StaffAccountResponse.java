package com.ferp.backend.dto;

import com.ferp.backend.enums.UserRole;

import java.time.Instant;

public record StaffAccountResponse(

        Long id,
        String username,
        UserRole role,
        boolean active,
        boolean mustChangePassword,
        Instant createdAt,
        Instant activatedAt,
        Instant disabledAt,
        Instant lastLoginAt,
        Instant passwordChangedAt

) {
}