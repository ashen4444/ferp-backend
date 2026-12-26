package com.ferp.backend.dto;

public record CourseModuleResponse(
        Long moduleId,
        String moduleCode,
        String moduleName,
        Short yearOfStudy,
        Short semester,
        Short creditValue,
        boolean everAssigned
) {
}
