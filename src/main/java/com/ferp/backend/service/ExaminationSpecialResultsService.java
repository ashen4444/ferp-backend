package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationMedicalDecisionRequest;
import com.ferp.backend.dto.ExaminationSpecialResultUpdateResponse;
import com.ferp.backend.dto.ExaminationSpecialResultsResponse;
import com.ferp.backend.dto.ExaminationWithheldDecisionRequest;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.ExaminationSessionRepository;
import com.ferp.backend.repository.StudentRepository;
import com.ferp.backend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class ExaminationSpecialResultsService {

    private final ExaminationSessionRepository sessions;
    private final CourseModuleRepository modules;
    private final ExaminationAttemptRepository attempts;
    private final StudentRepository students;
    private final UserRepository users;

    public ExaminationSpecialResultsService(ExaminationSessionRepository sessions,
                                            CourseModuleRepository modules, ExaminationAttemptRepository attempts,
                                            StudentRepository students, UserRepository users) {
        this.sessions = sessions;
        this.modules = modules;
        this.attempts = attempts;
        this.students = students;
        this.users = users;
    }

    public ExaminationSpecialResultsResponse getCandidates(Long sessionId, String username) {
        requireStaff(username, UserRole.JUNIOR_STAFF, UserRole.SENIOR_STAFF);
        ExaminationSession session = requireSession(sessionId);
        List<ExaminationSpecialResultsResponse.Candidate> candidates = attempts
                .findByExaminationSession_IdOrderByIdAsc(sessionId).stream()
                .map(this::toCandidate)
                .sorted(Comparator.comparing(ExaminationSpecialResultsResponse.Candidate::registrationNumber))
                .toList();
        return new ExaminationSpecialResultsResponse(session.getId(),
                session.getModule().getModuleCode(), session.getModule().getModuleName(),
                session.getExaminationAcademicYear(), candidates);
    }

    @Transactional
    public ExaminationSpecialResultUpdateResponse recordMedical(Long sessionId,
                                                                ExaminationMedicalDecisionRequest request, String username) {
        User staff = requireStaff(username, UserRole.JUNIOR_STAFF);
        if (request == null) throw badRequest("Medical decision is required");
        String number = normalizeNumber(request.registrationNumber());
        ExaminationAttempt.MedicalStatus desired = medicalStatus(request.medicalStatus());
        ExaminationSession session = lockSession(sessionId);
        ExaminationAttempt attempt = requireAttempt(session, number);
        if (attempt.getAttendanceStatus() != ExaminationAttempt.AttendanceStatus.ABSENT) {
            throw conflict("Medical decisions require an ABSENT examination attempt");
        }
        if (attempt.getMarks() != null || attempt.getCalculatedGrade() != null
                || attempt.getOfficialGrade() != null) {
            throw conflict("An absent medical attempt cannot contain ordinary marks or grades");
        }
        if (attempt.getMedicalStatus() == desired) return updateResponse(session, number, attempt, false);
        if (attempt.getMedicalStatus() != ExaminationAttempt.MedicalStatus.NOT_APPLIED) {
            throw conflict("A final medical decision cannot be changed in this workflow");
        }
        ExaminationAttempt next = subsequentAttempt(attempt);
        if (next != null && next.getAttemptType()
                == ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP
                && desired != ExaminationAttempt.MedicalStatus.APPROVED) {
            throw conflict("Medical decision conflicts with an existing medical follow-up attempt");
        }
        attempt.setMedicalStatus(desired);
        attempt.setUpdatedBy(staff);
        attempt.touch();
        attempts.saveAndFlush(attempt);
        return updateResponse(session, number, attempt, true);
    }

    @Transactional
    public ExaminationSpecialResultUpdateResponse recordWithheld(Long sessionId,
                                                                 ExaminationWithheldDecisionRequest request, String username) {
        User staff = requireStaff(username, UserRole.SENIOR_STAFF);
        if (request == null) throw badRequest("Withheld decision is required");
        String number = normalizeNumber(request.registrationNumber());
        ExaminationAttempt.WithheldStatus desired = withheldStatus(request.withheldStatus());
        ExaminationSession session = lockSession(sessionId);
        ExaminationAttempt attempt = requireAttempt(session, number);
        if (attempt.getAttendanceStatus() != ExaminationAttempt.AttendanceStatus.PRESENT) {
            throw conflict("Withheld decisions require a PRESENT examination attempt");
        }
        ExaminationAttempt.WithheldStatus current = attempt.getWithheldStatus();
        if (current == desired) return updateResponse(session, number, attempt, false);
        boolean allowed = (current == ExaminationAttempt.WithheldStatus.NONE
                && desired == ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION)
                || (current == ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION
                && (desired == ExaminationAttempt.WithheldStatus.CLEARED
                || desired == ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED));
        if (!allowed) throw conflict("Unsupported withheld status transition");
        ExaminationAttempt next = subsequentAttempt(attempt);
        if (next != null && ((next.getAttemptType() == ExaminationAttempt.AttemptType.WH_REPEAT
                && desired != ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED)
                || (next.getAttemptType() == ExaminationAttempt.AttemptType.ORDINARY_REPEAT
                && desired == ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED))) {
            throw conflict("Withheld decision conflicts with an existing subsequent attempt");
        }
        attempt.setWithheldStatus(desired);
        attempt.setUpdatedBy(staff);
        attempt.touch();
        attempts.saveAndFlush(attempt);
        return updateResponse(session, number, attempt, true);
    }

    private ExaminationSpecialResultsResponse.Candidate toCandidate(ExaminationAttempt attempt) {
        Student student = attempt.getStudentModuleRegistration().getAnnualRegistration().getStudent();
        return new ExaminationSpecialResultsResponse.Candidate(student.getRegistrationNumber(),
                student.getFullName(), attempt.getAttemptNumber(), attempt.getAttemptType(),
                attempt.getAttendanceStatus(), attempt.getMedicalStatus(), attempt.getWithheldStatus(),
                attempt.getPublicationStatus(), attempt.getMarks(), attempt.getCalculatedGrade(),
                attempt.getOfficialGrade(), attempt.getUpdatedAt());
    }

    private ExaminationSpecialResultUpdateResponse updateResponse(ExaminationSession session,
                                                                  String number, ExaminationAttempt attempt, boolean changed) {
        return new ExaminationSpecialResultUpdateResponse(session.getId(), number,
                attempt.getMedicalStatus().name(), attempt.getWithheldStatus().name(), changed,
                attempt.getUpdatedAt());
    }

    private ExaminationAttempt subsequentAttempt(ExaminationAttempt target) {
        return attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(
                        target.getStudentModuleRegistration().getId()).stream()
                .filter(item -> item.getAttemptNumber() > target.getAttemptNumber())
                .min(Comparator.comparing(ExaminationAttempt::getAttemptNumber))
                .orElse(null);
    }

    private ExaminationAttempt requireAttempt(ExaminationSession session, String number) {
        Student student = students.findByRegistrationNumber(number)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found"));
        List<ExaminationAttempt> matching = attempts.findBySessionForUpdate(session.getId()).stream()
                .filter(attempt -> student.getId().equals(attempt.getStudentModuleRegistration()
                        .getAnnualRegistration().getStudent().getId()))
                .toList();
        if (matching.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Examination attempt not found for this session and student");
        }
        if (matching.size() != 1) throw conflict("Multiple attempts match this student and session");
        return matching.getFirst();
    }

    private ExaminationSession requireSession(Long sessionId) {
        if (sessionId == null || sessionId < 1) throw badRequest("Invalid examination session ID");
        return sessions.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Examination session not found"));
    }

    private ExaminationSession lockSession(Long sessionId) {
        if (sessionId == null || sessionId < 1) throw badRequest("Invalid examination session ID");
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
            throw conflict("Examination session does not match its course module");
        }
        return session;
    }

    private User requireStaff(String username, UserRole... allowed) {
        User staff = users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Staff account not available"));
        if (!staff.isActive() || staff.isMustChangePassword()
                || java.util.Arrays.stream(allowed).noneMatch(role -> role == staff.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Staff access denied");
        }
        return staff;
    }

    private String normalizeNumber(String value) {
        String number = value == null ? "" : value.strip().toUpperCase(Locale.ROOT);
        if (!number.matches("[A-Z]{2}/[0-9]{4}/(00[1-9]|0[1-9][0-9]|[12][0-9]{2}|300)")) {
            throw badRequest("Invalid student registration number");
        }
        return number;
    }

    private ExaminationAttempt.MedicalStatus medicalStatus(String value) {
        if ("APPROVED".equals(value)) return ExaminationAttempt.MedicalStatus.APPROVED;
        if ("REJECTED".equals(value)) return ExaminationAttempt.MedicalStatus.REJECTED;
        throw badRequest("Medical status must be APPROVED or REJECTED");
    }

    private ExaminationAttempt.WithheldStatus withheldStatus(String value) {
        if ("UNDER_INVESTIGATION".equals(value)) {
            return ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION;
        }
        if ("CLEARED".equals(value)) return ExaminationAttempt.WithheldStatus.CLEARED;
        if ("PENALTY_CONFIRMED".equals(value)) {
            return ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED;
        }
        throw badRequest("Withheld status must be UNDER_INVESTIGATION, CLEARED or PENALTY_CONFIRMED");
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
