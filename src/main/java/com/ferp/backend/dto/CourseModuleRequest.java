package com.ferp.backend.dto;

import java.math.BigDecimal;

public record CourseModuleRequest(
        String moduleCode,
        String moduleName,
        BigDecimal yearOfStudy,
        BigDecimal semester,
        BigDecimal creditValue
) {
}
