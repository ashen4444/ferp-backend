package com.ferp.backend.dto;

public record StudentModuleCorrectionRequest(
        String moduleCode,
        String registrationCategory
) {
}
