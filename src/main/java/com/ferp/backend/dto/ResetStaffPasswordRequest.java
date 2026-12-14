package com.ferp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetStaffPasswordRequest(

        @NotBlank(message = "Temporary password is required")
        @Size(max = 5)
        String temporaryPassword

) {

    @Override
    public String toString() {
        return "ResetStaffPasswordRequest[credentials redacted]";
    }
}
