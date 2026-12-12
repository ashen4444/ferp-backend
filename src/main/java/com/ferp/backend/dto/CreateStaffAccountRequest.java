package com.ferp.backend.dto;

import com.ferp.backend.enums.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateStaffAccountRequest(

        @NotBlank(message = "Username is required")
        @Size(max = 100)
        String username,

        @NotNull(message = "Role is required")
        UserRole role,

        @NotBlank(message = "Temporary password is required")
        @Size(max = 5)
        String temporaryPassword

) {

    @Override
    public String toString() {
        return "CreateStaffAccountRequest[credentials redacted]";
    }
}