package com.ferp.backend.dto;

import java.util.List;

public record StudentAcademicSummaryResponse(
        Scope scope,
        Integer selectedYear,
        Integer selectedSemester,
        List<Integer> availableYears,
        CreditTotals totals,
        List<YearSummary> years
) {
    public enum Scope { OVERALL, YEAR, SEMESTER }

    public record CreditTotals(
            int registeredCredits,
            int earnedCredits,
            int remainingCredits,
            int registeredModules,
            int earnedModules
    ) { }

    public record YearSummary(
            int yearOfStudy,
            CreditTotals totals,
            List<SemesterSummary> semesters
    ) { }

    public record SemesterSummary(int semester, CreditTotals totals) { }
}
