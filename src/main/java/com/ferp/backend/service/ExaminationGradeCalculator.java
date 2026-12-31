package com.ferp.backend.service;

import com.ferp.backend.entity.ExaminationAttempt.AttemptType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class ExaminationGradeCalculator {

    public GradeResult calculate(BigDecimal marks, AttemptType attemptType) {
        int value = validateMarks(marks);
        if (attemptType == null) throw new IllegalArgumentException("Attempt type is required");

        String calculated = value >= 85 ? "A+"
                : value >= 70 ? "A"
                : value >= 65 ? "A-"
                : value >= 60 ? "B+"
                : value >= 55 ? "B"
                : value >= 50 ? "B-"
                : value >= 45 ? "C+"
                : value >= 40 ? "C"
                : value >= 35 ? "C-"
                : value >= 30 ? "D+"
                : value >= 25 ? "D" : "E";
        boolean capped = attemptType == AttemptType.ORDINARY_REPEAT
                || attemptType == AttemptType.WH_REPEAT;
        String official = capped && value > 44 ? "C" : calculated;
        return new GradeResult(calculated, official);
    }

    public int validateMarks(BigDecimal marks) {
        if (marks == null) throw new IllegalArgumentException("Marks are required");
        if (marks.compareTo(BigDecimal.ZERO) < 0 || marks.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Marks must be between 0 and 100");
        }
        if (marks.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Fractional marks are not supported; enter a whole number");
        }
        return marks.intValueExact();
    }

    public record GradeResult(String calculatedGrade, String officialGrade) { }
}
