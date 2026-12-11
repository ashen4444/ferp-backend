package com.ferp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(

        @NotBlank
        @Size(max = 1024)
        String currentPassword,

        @NotBlank
        @Size(min = 5, max = 128)
        String newPassword

) {
    @Override
    public String toString() {
        return "ChangePasswordRequest[credentials redacted]";
    }
}