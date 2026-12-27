package com.ferp.backend.dto;

import com.ferp.backend.entity.StudentModuleRegistration.RegistrationCategory;
import com.ferp.backend.entity.StudentModuleRegistration.RegistrationStatus;

import java.util.List;

public record StudentAnnualRegistrationResponse(
        Long id,
        String registrationNumber,
        String nameWithInitials,
        String fullName,
        String academicYear,
        Short academicLevel,
        List<RegisteredModule> modules,
        int compulsoryRegisteredCredits,
        int optionalRegisteredCredits,
        int auxiliaryRegisteredCredits,
        int totalRegisteredCredits,
        int semesterIRegisteredCredits,
        int semesterIIRegisteredCredits
) {
    public record RegisteredModule(
            Long registrationId,
            String moduleCode,
            String moduleName,
            Short semester,
            RegistrationCategory registrationCategory,
            RegistrationStatus registrationStatus,
            Short creditValue
    ) {
    }
}
