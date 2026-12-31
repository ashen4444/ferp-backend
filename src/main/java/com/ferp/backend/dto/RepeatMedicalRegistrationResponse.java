package com.ferp.backend.dto;

import com.ferp.backend.entity.RepeatMedicalRegistration.RegistrationStatus;
import com.ferp.backend.entity.RepeatMedicalRegistration.RegistrationType;

import java.time.Instant;

public record RepeatMedicalRegistrationResponse(
        Long id,
        String registrationNumber,
        String nameWithInitials,
        String fullName,
        String moduleCode,
        String moduleName,
        String examinationAcademicYear,
        Short semester,
        RegistrationType registrationType,
        RegistrationStatus registrationStatus,
        String createdBy,
        Instant createdAt
) { }
