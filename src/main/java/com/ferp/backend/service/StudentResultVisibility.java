package com.ferp.backend.service;

import com.ferp.backend.entity.ExaminationAttempt;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class StudentResultVisibility {

    private static final Set<String> PASSING_GRADES = Set.of(
            "A+", "A", "A-", "B+", "B", "B-", "C+", "C");

    public Display display(ExaminationAttempt attempt) {
        if (attempt.getWithheldStatus() == ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION
                || attempt.getWithheldStatus() == ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED) {
            return new Display("WH", "With-held");
        }
        if (attempt.getAttendanceStatus() == ExaminationAttempt.AttendanceStatus.ABSENT) {
            if (attempt.getMedicalStatus() == ExaminationAttempt.MedicalStatus.APPROVED) {
                return new Display("MED", "Medical approved");
            }
            if (attempt.getMedicalStatus() == ExaminationAttempt.MedicalStatus.REJECTED) {
                return new Display("AB", "Medical rejected");
            }
            return new Display("AB", "Absent");
        }
        String ordinary = attempt.getPublicationStatus() == ExaminationAttempt.PublicationStatus.PUBLISHED
                && attempt.getOfficialGrade() != null ? attempt.getOfficialGrade() : "Pending";
        if (attempt.getWithheldStatus() == ExaminationAttempt.WithheldStatus.CLEARED) {
            return new Display(ordinary, "With held cleared");
        }
        return new Display(ordinary, "");
    }

    public boolean earnsCredits(ExaminationAttempt attempt) {
        return attempt.getAttendanceStatus() == ExaminationAttempt.AttendanceStatus.PRESENT
                && attempt.getMedicalStatus() == ExaminationAttempt.MedicalStatus.NOT_APPLIED
                && PASSING_GRADES.contains(display(attempt).result());
    }

    public record Display(String result, String status) { }
}
