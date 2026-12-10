package com.ferp.backend.dto;

import com.ferp.backend.enums.UserRole;

public record LoginResponse(

        String username,
        UserRole role,
        boolean mustChangePassword

) {
}
