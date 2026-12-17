
package com.ferp.backend.dto;

public record StudentImportRow(
        String registrationNumber,
        String nameWithInitials,
        String fullName,
        String universityEmail,
        String phoneNumber
) {
}

