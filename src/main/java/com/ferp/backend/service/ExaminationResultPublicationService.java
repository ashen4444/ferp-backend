package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationCandidatesResponse;
import com.ferp.backend.dto.ExaminationPublicationConfirmationResponse;
import com.ferp.backend.dto.ExaminationPublicationReviewResponse;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.ExaminationSessionRepository;
import com.ferp.backend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class ExaminationResultPublicationService {

    private final ExaminationSessionRepository sessions;
    private final CourseModuleRepository modules;
    private final ExaminationAttemptRepository attempts;
    private final ExaminationAttendanceService attendance;
    private final ExaminationMarksImportService marksImport;
    private final ExaminationGradeCalculator grades;
    private final UserRepository users;

    public ExaminationResultPublicationService(ExaminationSessionRepository sessions,
            CourseModuleRepository modules, ExaminationAttemptRepository attempts,
            ExaminationAttendanceService attendance, ExaminationMarksImportService marksImport,
            ExaminationGradeCalculator grades, UserRepository users) {
        this.sessions = sessions;
        this.modules = modules;
        this.attempts = attempts;
        this.attendance = attendance;
        this.marksImport = marksImport;
        this.grades = grades;
        this.users = users;
    }

    public ExaminationPublicationReviewResponse preview(Long sessionId, String username) {
        requireStaff(username, false);
        ExaminationSession session = requireSession(sessionId);
        return review(session, attempts.findByExaminationSession_IdOrderByIdAsc(sessionId));
    }

    @Transactional
    public ExaminationPublicationConfirmationResponse publish(Long sessionId, String username) {
        User senior = requireStaff(username, true);
        ExaminationSession session = lockSession(sessionId);
        List<ExaminationAttempt> sessionAttempts = attempts.findBySessionForUpdate(sessionId);
        ExaminationPublicationReviewResponse review = review(session, sessionAttempts);
        if (!review.canPublish()) {
            String detail = review.problems().isEmpty() ? "Publication is not ready"
                    : review.problems().getFirst().message();
            throw new ResponseStatusException(HttpStatus.CONFLICT, detail);
        }
        Instant publishedAt = Instant.now();
        int publishedCount = 0;
        for (ExaminationAttempt attempt : sessionAttempts) {
            if (attempt.getAttendanceStatus() != ExaminationAttempt.AttendanceStatus.PRESENT) continue;
            int changed = attempts.publishIfUnpublished(attempt.getId(), senior, publishedAt,
                    ExaminationAttempt.PublicationStatus.PUBLISHED,
                    ExaminationAttempt.PublicationStatus.UNPUBLISHED);
            if (changed != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Publication state changed while confirming results");
            }
            publishedCount++;
        }
        return new ExaminationPublicationConfirmationResponse(sessionId, publishedCount,
                review.absentCandidates(), "PUBLISHED", senior.getUsername(), publishedAt);
    }

    private ExaminationPublicationReviewResponse review(ExaminationSession session,
            List<ExaminationAttempt> sessionAttempts) {
        List<ExaminationCandidatesResponse.Candidate> candidates = attendance
                .getCandidates(session.getId()).candidates();
        Map<String, ExaminationAttempt> byNumber = new HashMap<>();
        List<ExaminationPublicationReviewResponse.Problem> problems = new ArrayList<>();
        List<ExaminationPublicationReviewResponse.Result> results = new ArrayList<>();
        Set<String> eligible = new HashSet<>();
        for (ExaminationCandidatesResponse.Candidate candidate : candidates) {
            eligible.add(candidate.registrationNumber());
        }
        for (ExaminationAttempt attempt : sessionAttempts) {
            String number = attempt.getStudentModuleRegistration().getAnnualRegistration()
                    .getStudent().getRegistrationNumber();
            if (byNumber.putIfAbsent(number, attempt) != null) {
                problem(problems, number, "Multiple examination attempts exist for this candidate");
            }
            if (!eligible.contains(number)) {
                problem(problems, number, "Examination attempt is not linked to an eligible candidate");
            }
            if (!session.getId().equals(attempt.getExaminationSession().getId())) {
                problem(problems, number, "Examination attempt belongs to a different session");
            }
        }
        if (session.getAttendanceStatus() != ExaminationSession.AttendanceStatus.COMPLETED) {
            problem(problems, null, "Examination attendance is not completed");
        }
        int present = 0;
        int absent = 0;
        int complete = 0;
        int incomplete = 0;
        int activeWh = 0;
        int completeWh = 0;
        int medicalApproved = 0;
        int medicalRejected = 0;
        int published = 0;
        for (ExaminationCandidatesResponse.Candidate candidate : candidates) {
            String number = candidate.registrationNumber();
            ExaminationAttempt attempt = byNumber.get(number);
            if (attempt == null) {
                problem(problems, number, "Eligible candidate has no examination attempt");
                continue;
            }
            boolean relationshipValid = marksImport.matchesCandidate(session, candidate, attempt);
            if (!relationshipValid) {
                problem(problems, number, "Examination attempt does not match candidate registration or history");
            }
            if (candidate.attendanceStatus() != attempt.getAttendanceStatus()) {
                problem(problems, number, "Candidate and attempt attendance do not match");
            }
            if (attempt.getPublicationStatus() == ExaminationAttempt.PublicationStatus.UNPUBLISHED) {
                if (attempt.getPublishedBy() != null || attempt.getPublishedAt() != null) {
                    problem(problems, number, "Unpublished attempt has publication metadata");
                }
            } else if (attempt.getPublicationStatus() == ExaminationAttempt.PublicationStatus.PUBLISHED) {
                if (attempt.getPublishedBy() == null || attempt.getPublishedAt() == null) {
                    problem(problems, number, "Published attempt is missing publication metadata");
                }
            } else {
                problem(problems, number, "Invalid publication status");
            }
            boolean active = attempt.getWithheldStatus()
                    == ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION
                    || attempt.getWithheldStatus()
                        == ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED;
            if (active) activeWh++;
            if (attempt.getAttendanceStatus() == ExaminationAttempt.AttendanceStatus.PRESENT) {
                present++;
                if (attempt.getPublicationStatus() == ExaminationAttempt.PublicationStatus.PUBLISHED) {
                    published++;
                }
                boolean validGrade = validGrade(attempt, number, problems);
                if (attempt.getMedicalStatus() != ExaminationAttempt.MedicalStatus.NOT_APPLIED) {
                    problem(problems, number, "PRESENT result has a medical decision");
                    validGrade = false;
                }
                if (validGrade && relationshipValid) {
                    complete++;
                    if (active) completeWh++;
                } else {
                    incomplete++;
                }
            } else if (attempt.getAttendanceStatus() == ExaminationAttempt.AttendanceStatus.ABSENT) {
                absent++;
                if (attempt.getMarks() != null || attempt.getCalculatedGrade() != null
                        || attempt.getOfficialGrade() != null) {
                    problem(problems, number, "ABSENT candidate has ordinary marks or grades");
                }
                if (attempt.getPublicationStatus() != ExaminationAttempt.PublicationStatus.UNPUBLISHED) {
                    problem(problems, number, "ABSENT candidate has an ordinary published result");
                }
                if (active) problem(problems, number, "ABSENT candidate has an active WH restriction");
                if (attempt.getMedicalStatus() == ExaminationAttempt.MedicalStatus.APPROVED) {
                    medicalApproved++;
                } else if (attempt.getMedicalStatus() == ExaminationAttempt.MedicalStatus.REJECTED) {
                    medicalRejected++;
                }
            } else {
                problem(problems, number, "Examination attendance is NOT_RECORDED");
            }
            results.add(new ExaminationPublicationReviewResponse.Result(number, candidate.fullName(),
                    attempt.getAttendanceStatus(), attempt.getAttemptType(),
                    attempt.getMedicalStatus(), attempt.getWithheldStatus(),
                    attempt.getPublicationStatus(), attempt.getMarks(),
                    attempt.getCalculatedGrade(), attempt.getOfficialGrade()));
        }
        if (present == 0) problem(problems, null, "No PRESENT ordinary results are available to publish");
        String state = "UNPUBLISHED";
        if (present > 0 && published == present) {
            state = "ALREADY_PUBLISHED";
            problem(problems, null, "Examination session has already been published");
        } else if (published > 0) {
            state = "MIXED";
            problem(problems, null, "Examination session has mixed published and unpublished results");
        }
        results.sort(Comparator.comparing(ExaminationPublicationReviewResponse.Result::registrationNumber));
        return new ExaminationPublicationReviewResponse(session.getId(),
                session.getModule().getModuleCode(), session.getModule().getModuleName(),
                session.getExaminationAcademicYear(), session.getSemester(),
                session.getAttendanceStatus(), candidates.size(), present, absent, complete, incomplete,
                activeWh, completeWh, medicalApproved, medicalRejected, published,
                problems.isEmpty(), state, List.copyOf(problems), List.copyOf(results));
    }

    private boolean validGrade(ExaminationAttempt attempt, String number,
            List<ExaminationPublicationReviewResponse.Problem> problems) {
        boolean complete = true;
        if (attempt.getMarks() == null) {
            problem(problems, number, "PRESENT candidate is missing numerical marks");
            complete = false;
        }
        if (attempt.getCalculatedGrade() == null) {
            problem(problems, number, "PRESENT candidate is missing calculated grade");
            complete = false;
        }
        if (attempt.getOfficialGrade() == null) {
            problem(problems, number, "PRESENT candidate is missing official grade");
            complete = false;
        }
        if (!complete) return false;
        try {
            var expected = grades.calculate(attempt.getMarks(), attempt.getAttemptType());
            if (!expected.calculatedGrade().equals(attempt.getCalculatedGrade())
                    || !expected.officialGrade().equals(attempt.getOfficialGrade())) {
                problem(problems, number, "Stored grades do not match marks or attempt restrictions");
                return false;
            }
        } catch (IllegalArgumentException error) {
            problem(problems, number, "Invalid numerical marks or attempt type: " + error.getMessage());
            return false;
        }
        return true;
    }

    private void problem(List<ExaminationPublicationReviewResponse.Problem> problems,
            String number, String message) {
        problems.add(new ExaminationPublicationReviewResponse.Problem(number, message));
    }

    private ExaminationSession requireSession(Long sessionId) {
        if (sessionId == null || sessionId < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid examination session ID");
        }
        return sessions.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Examination session not found"));
    }

    private ExaminationSession lockSession(Long sessionId) {
        if (sessionId == null || sessionId < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid examination session ID");
        }
        Long moduleId = sessions.findModuleIdById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Examination session not found"));
        CourseModule module = modules.findByIdForUpdate(moduleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found"));
        ExaminationSession session = sessions.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Examination session not found"));
        if (!module.getModuleId().equals(session.getModule().getModuleId())
                || !module.getSemester().equals(session.getSemester())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination session does not match its course module");
        }
        return session;
    }

    private User requireStaff(String username, boolean seniorOnly) {
        User staff = users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Staff account not available"));
        if (!staff.isActive() || staff.isMustChangePassword()
                || (seniorOnly && staff.getRole() != UserRole.SENIOR_STAFF)
                || (!seniorOnly && staff.getRole() != UserRole.JUNIOR_STAFF
                    && staff.getRole() != UserRole.SENIOR_STAFF)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Staff access denied");
        }
        return staff;
    }
}
