package com.ferp.backend.dto;

import com.ferp.backend.entity.ExaminationAttempt.AttendanceStatus;

import java.util.List;

public record ExaminationCandidatesResponse(
        ExaminationSessionResponse session,
        List<Candidate> candidates
) {
    public enum CandidateSource { INITIAL, REPEAT, MEDICAL }

    public record Candidate(
            String registrationNumber,
            String nameWithInitials,
            String fullName,
            CandidateSource source,
            AttendanceStatus attendanceStatus
    ) { }
}
