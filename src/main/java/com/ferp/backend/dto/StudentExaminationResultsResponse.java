package com.ferp.backend.dto;

import java.util.List;

public record StudentExaminationResultsResponse(
        List<Integer> availableYears,
        List<YearResults> years
) {
    public record YearResults(int yearOfStudy, List<SemesterResults> semesters) { }

    public record SemesterResults(int semester, List<ResultRow> results) { }

    public record ResultRow(
            String moduleCode,
            String courseModuleName,
            short attempt,
            String attemptType,
            String examinationAcademicYear,
            String result,
            String status
    ) { }
}
