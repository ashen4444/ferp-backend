package com.ferp.backend.service;

import com.ferp.backend.dto.CreateExaminationSessionRequest;
import com.ferp.backend.dto.ExaminationAttendanceRequest;
import com.ferp.backend.dto.ExaminationCandidatesResponse;
import com.ferp.backend.dto.ExaminationCandidatesResponse.Candidate;
import com.ferp.backend.dto.ExaminationCandidatesResponse.CandidateSource;
import com.ferp.backend.dto.ExaminationSessionResponse;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationAttempt.AttemptType;
import com.ferp.backend.entity.ExaminationAttempt.AttendanceStatus;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.entity.RepeatMedicalRegistration;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.ExaminationSessionRepository;
import com.ferp.backend.repository.RepeatMedicalRegistrationRepository;
import com.ferp.backend.repository.StudentModuleRegistrationRepository;
import com.ferp.backend.repository.UserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class ExaminationAttendanceService {

    private final CourseModuleRepository modules;
    private final ExaminationSessionRepository sessions;
    private final StudentModuleRegistrationRepository originals;
    private final RepeatMedicalRegistrationRepository registrations;
    private final ExaminationAttemptRepository attempts;
    private final UserRepository users;

    public ExaminationAttendanceService(CourseModuleRepository modules,
            ExaminationSessionRepository sessions, StudentModuleRegistrationRepository originals,
            RepeatMedicalRegistrationRepository registrations,
            ExaminationAttemptRepository attempts, UserRepository users) {
        this.modules = modules;
        this.sessions = sessions;
        this.originals = originals;
        this.registrations = registrations;
        this.attempts = attempts;
        this.users = users;
    }

    @Transactional
    public ExaminationSessionResponse createOrReuseSession(
            CreateExaminationSessionRequest request, String staffUsername) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Session details are required");
        }
        String code = normalizeModuleCode(request.moduleCode());
        String year = normalizeAcademicYear(request.examinationAcademicYear());
        User staff = requireJuniorStaff(staffUsername);
        CourseModule found = modules.findByModuleCode(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found: " + code));
        CourseModule module = modules.findByIdForUpdate(found.getModuleId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found: " + code));
        if (!code.equals(module.getModuleCode())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Course module not found: " + code);
        }
        ExaminationSession session = sessions.findByModuleAndYearForUpdate(module.getModuleId(), year)
                .orElse(null);
        if (session == null) {
            session = new ExaminationSession();
            session.setModule(module);
            session.setExaminationAcademicYear(year);
            session.setSemester(module.getSemester());
            session.setAttendanceStatus(ExaminationSession.AttendanceStatus.NOT_COMPLETED);
            session.setCreatedBy(staff);
            try {
                session = sessions.saveAndFlush(session);
            } catch (DataIntegrityViolationException error) {
                if (hasConstraint(error, "uq_examination_session_module_year")) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Examination session was created concurrently; retry", error);
                }
                throw error;
            }
        } else if (!module.getSemester().equals(session.getSemester())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Existing examination session semester differs from module definition");
        }
        return toSessionResponse(session);
    }

    public ExaminationSessionResponse getSession(Long sessionId) {
        return toSessionResponse(requireSession(sessionId));
    }

    public ExaminationSessionResponse findSession(String moduleCode, String academicYear) {
        String code = normalizeModuleCode(moduleCode);
        String year = normalizeAcademicYear(academicYear);
        CourseModule module = modules.findByModuleCode(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found: " + code));
        ExaminationSession session = sessions.findByModule_ModuleIdAndExaminationAcademicYear(
                        module.getModuleId(), year)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Examination session not found"));
        return toSessionResponse(session);
    }

    public ExaminationCandidatesResponse getCandidates(Long sessionId) {
        ExaminationSession session = requireSession(sessionId);
        return candidateResponse(session, resolveCandidates(session));
    }

    @Transactional
    public ExaminationCandidatesResponse recordAttendance(
            Long sessionId, ExaminationAttendanceRequest request, String staffUsername) {
        List<RequestedAttendance> entries = validateAttendance(request);
        User staff = requireJuniorStaff(staffUsername);
        ExaminationSession session = lockSession(sessionId);
        requireOpen(session);
        List<EligibleCandidate> roster = resolveCandidates(session);
        Map<String, EligibleCandidate> byNumber = new HashMap<>();
        for (EligibleCandidate candidate : roster) {
            byNumber.put(candidate.student().getRegistrationNumber(), candidate);
        }
        // Resolve every entry before writing; a late integrity failure still rolls back the transaction.
        List<PlannedAttendance> planned = new ArrayList<>();
        for (RequestedAttendance entry : entries) {
            EligibleCandidate candidate = byNumber.get(entry.registrationNumber());
            if (candidate == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Student is not an eligible examination candidate: " + entry.registrationNumber());
            }
            planned.add(new PlannedAttendance(candidate, entry.status(), planAttempt(session, candidate)));
        }
        for (PlannedAttendance item : planned) {
            ExaminationAttempt attempt = item.plan().existing();
            if (attempt == null) {
                attempt = new ExaminationAttempt();
                attempt.setStudentModuleRegistration(item.candidate().original());
                attempt.setExaminationSession(session);
                attempt.setRepeatMedicalRegistration(item.candidate().registration());
                attempt.setAttemptNumber(item.plan().number());
                attempt.setAttemptType(item.plan().type());
                attempt.setCreatedBy(staff);
            } else {
                attempt.touch();
            }
            attempt.setAttendanceStatus(item.status());
            attempt.setUpdatedBy(staff);
            try {
                attempts.saveAndFlush(attempt);
            } catch (DataIntegrityViolationException error) {
                if (hasConstraint(error, "uq_examination_attempt_registration_number")
                        || hasConstraint(error, "uq_examination_attempt_session_registration")
                        || hasConstraint(error, "uq_examination_attempt_repeat_medical_registration")) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Examination attempt was created concurrently; retry", error);
                }
                throw error;
            }
        }
        return candidateResponse(session, roster);
    }

    @Transactional
    public ExaminationSessionResponse completeAttendance(Long sessionId, String staffUsername) {
        User staff = requireJuniorStaff(staffUsername);
        ExaminationSession session = lockSession(sessionId);
        requireOpen(session);
        List<EligibleCandidate> roster = resolveCandidates(session);
        if (roster.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Attendance cannot be completed without eligible candidates");
        }
        Set<Long> eligibleOriginalIds = new HashSet<>();
        for (EligibleCandidate candidate : roster) eligibleOriginalIds.add(candidate.original().getId());
        List<ExaminationAttempt> sessionAttempts = attempts.findByExaminationSession_IdOrderByIdAsc(sessionId);
        Set<Long> seenOriginalIds = new HashSet<>();
        for (ExaminationAttempt attempt : sessionAttempts) {
            Long originalId = attempt.getStudentModuleRegistration().getId();
            if (!eligibleOriginalIds.contains(originalId) || !seenOriginalIds.add(originalId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Examination session contains an ineligible or duplicate attempt");
            }
        }
        for (EligibleCandidate candidate : roster) {
            AttemptPlan plan = planAttempt(session, candidate);
            if (plan.existing() == null || plan.existing().getAttendanceStatus() == AttendanceStatus.NOT_RECORDED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Attendance is not recorded for " + candidate.student().getRegistrationNumber());
            }
        }
        session.setAttendanceStatus(ExaminationSession.AttendanceStatus.COMPLETED);
        session.setAttendanceCompletedBy(staff);
        session.setAttendanceCompletedAt(Instant.now());
        return toSessionResponse(sessions.saveAndFlush(session));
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
        // Module first, session second: the same order used by repeat/medical registration.
        CourseModule module = modules.findByIdForUpdate(moduleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found"));
        ExaminationSession locked = sessions.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Examination session not found"));
        if (!module.getModuleId().equals(locked.getModule().getModuleId())
                || !module.getSemester().equals(locked.getSemester())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination session does not match the course module");
        }
        return locked;
    }

    private void requireOpen(ExaminationSession session) {
        if (session.getAttendanceStatus() != ExaminationSession.AttendanceStatus.NOT_COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination attendance is already completed");
        }
    }

    private List<EligibleCandidate> resolveCandidates(ExaminationSession session) {
        Long moduleId = session.getModule().getModuleId();
        Map<String, EligibleCandidate> byNumber = new LinkedHashMap<>();
        for (StudentModuleRegistration original : originals
                .findByModule_ModuleIdAndAnnualRegistration_AcademicYearAndRegistrationStatus(
                        moduleId, session.getExaminationAcademicYear(),
                        StudentModuleRegistration.RegistrationStatus.ACTIVE)) {
            addCandidate(byNumber, new EligibleCandidate(original,
                    original.getAnnualRegistration().getStudent(), null, CandidateSource.INITIAL));
        }
        for (RepeatMedicalRegistration registration : registrations
                .findByExaminationSession_IdAndRegistrationStatus(session.getId(),
                        RepeatMedicalRegistration.RegistrationStatus.REGISTERED)) {
            StudentModuleRegistration original = registration.getStudentModuleRegistration();
            if (!moduleId.equals(original.getModule().getModuleId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Accepted registration references a different course module");
            }
            CandidateSource source = registration.getRegistrationType()
                    == RepeatMedicalRegistration.RegistrationType.MEDICAL
                    ? CandidateSource.MEDICAL : CandidateSource.REPEAT;
            addCandidate(byNumber, new EligibleCandidate(original,
                    original.getAnnualRegistration().getStudent(), registration, source));
        }
        return byNumber.values().stream()
                .sorted(Comparator.comparing(candidate -> candidate.student().getRegistrationNumber()))
                .toList();
    }

    private void addCandidate(Map<String, EligibleCandidate> byNumber, EligibleCandidate candidate) {
        String number = candidate.student().getRegistrationNumber();
        if (byNumber.putIfAbsent(number, candidate) != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Student appears more than once in the examination roster: " + number);
        }
    }

    private AttemptPlan planAttempt(ExaminationSession session, EligibleCandidate candidate) {
        List<ExaminationAttempt> history = attempts
                .findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(candidate.original().getId());
        ExaminationAttempt current = null;
        List<ExaminationAttempt> previous = new ArrayList<>();
        for (ExaminationAttempt attempt : history) {
            if (session.getId().equals(attempt.getExaminationSession().getId())) {
                if (current != null) throw historyConflict(candidate, "duplicate current attempt");
                current = attempt;
            } else {
                previous.add(attempt);
            }
        }
        String previousYear = null;
        for (int i = 0; i < previous.size(); i++) {
            ExaminationAttempt attempt = previous.get(i);
            String year = attempt.getExaminationSession().getExaminationAcademicYear();
            if (attempt.getAttemptNumber() != i + 1
                    || !candidate.original().getId().equals(attempt.getStudentModuleRegistration().getId())
                    || !session.getModule().getModuleId().equals(
                            attempt.getExaminationSession().getModule().getModuleId())
                    || attempt.getAttendanceStatus() == AttendanceStatus.NOT_RECORDED
                    || year.compareTo(session.getExaminationAcademicYear()) >= 0
                    || (previousYear != null && year.compareTo(previousYear) <= 0)
                    || (i == 0 && (attempt.getAttemptType() != AttemptType.INITIAL
                            || attempt.getRepeatMedicalRegistration() != null
                            || !year.equals(candidate.original().getAnnualRegistration().getAcademicYear())))
                    || (i > 0 && (attempt.getAttemptType() == AttemptType.INITIAL
                            || attempt.getRepeatMedicalRegistration() == null))) {
                throw historyConflict(candidate, "previous attempts are incomplete or inconsistent");
            }
            if (i > 0) {
                RepeatMedicalRegistration priorRegistration = attempt.getRepeatMedicalRegistration();
                if (!candidate.original().getId().equals(
                            priorRegistration.getStudentModuleRegistration().getId())
                        || !attempt.getExaminationSession().getId().equals(
                            priorRegistration.getExaminationSession().getId())
                        || priorRegistration.getRegistrationStatus()
                            != RepeatMedicalRegistration.RegistrationStatus.REGISTERED) {
                    throw historyConflict(candidate, "previous attempt registration does not match");
                }
                ExaminationAttempt preceding = previous.get(i - 1);
                AttemptType expectedPriorType;
                if (priorRegistration.getRegistrationType()
                        == RepeatMedicalRegistration.RegistrationType.MEDICAL) {
                    if (preceding.getMedicalStatus() != ExaminationAttempt.MedicalStatus.APPROVED) {
                        throw historyConflict(candidate, "previous medical follow-up lacks approved medical history");
                    }
                    expectedPriorType = AttemptType.MEDICAL_FOLLOW_UP;
                } else {
                    expectedPriorType = preceding.getWithheldStatus()
                            == ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED
                            ? AttemptType.WH_REPEAT : AttemptType.ORDINARY_REPEAT;
                }
                if (attempt.getAttemptType() != expectedPriorType) {
                    throw historyConflict(candidate, "previous attempt type does not match its history");
                }
            }
            previousYear = year;
        }
        AttemptType type;
        if (candidate.registration() == null) {
            if (!previous.isEmpty()) {
                throw historyConflict(candidate, "initial candidate already has previous attempts");
            }
            type = AttemptType.INITIAL;
        } else {
            if (previous.isEmpty()) {
                throw historyConflict(candidate, "required previous examination attempt is missing");
            }
            ExaminationAttempt latest = previous.getLast();
            if (candidate.registration().getRegistrationType()
                    == RepeatMedicalRegistration.RegistrationType.MEDICAL) {
                if (latest.getMedicalStatus() != ExaminationAttempt.MedicalStatus.APPROVED) {
                    throw historyConflict(candidate, "approved medical result is missing");
                }
                type = AttemptType.MEDICAL_FOLLOW_UP;
            } else {
                type = latest.getWithheldStatus() == ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED
                        ? AttemptType.WH_REPEAT : AttemptType.ORDINARY_REPEAT;
            }
        }
        if (previous.size() >= Short.MAX_VALUE) {
            throw historyConflict(candidate, "attempt number exceeds the supported range");
        }
        short number = (short) (previous.size() + 1);
        if (current != null && (current.getAttemptNumber() != number
                || current.getAttemptType() != type
                || !candidate.original().getId().equals(current.getStudentModuleRegistration().getId())
                || (candidate.registration() == null
                        ? current.getRepeatMedicalRegistration() != null
                        : current.getRepeatMedicalRegistration() == null
                            || !candidate.registration().getId().equals(
                                    current.getRepeatMedicalRegistration().getId())))) {
            throw historyConflict(candidate, "current attempt does not match the accepted candidate");
        }
        return new AttemptPlan(current, number, type);
    }

    private ResponseStatusException historyConflict(EligibleCandidate candidate, String detail) {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "Cannot record attendance for " + candidate.student().getRegistrationNumber()
                        + " in " + candidate.original().getModule().getModuleCode() + ": " + detail);
    }

    private List<RequestedAttendance> validateAttendance(ExaminationAttendanceRequest request) {
        if (request == null || request.entries() == null || request.entries().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At least one attendance entry is required");
        }
        List<RequestedAttendance> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExaminationAttendanceRequest.Entry entry : request.entries()) {
            String number = normalizeRegistrationNumber(entry == null ? null : entry.registrationNumber());
            if (!seen.add(number)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Student selected more than once: " + number);
            }
            AttendanceStatus status;
            try {
                status = AttendanceStatus.valueOf(entry.attendanceStatus());
            } catch (IllegalArgumentException | NullPointerException error) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Invalid attendance status for " + number);
            }
            if (status == AttendanceStatus.NOT_RECORDED) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Attendance must be PRESENT or ABSENT for " + number);
            }
            result.add(new RequestedAttendance(number, status));
        }
        return result;
    }

    private User requireJuniorStaff(String username) {
        User staff = users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Staff account not available"));
        if (staff.getRole() != UserRole.JUNIOR_STAFF || !staff.isActive()
                || staff.isMustChangePassword()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Junior staff access required");
        }
        return staff;
    }

    private String normalizeAcademicYear(String raw) {
        String year = raw == null ? "" : raw.strip();
        if (!year.matches("[0-9]{4}/[0-9]{4}")
                || Integer.parseInt(year.substring(5))
                    != Integer.parseInt(year.substring(0, 4)) + 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Examination academic year must be consecutive YYYY/YYYY years");
        }
        return year;
    }

    private String normalizeModuleCode(String raw) {
        String code = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z]{4} [1-4][12][0-9]{2}[1-9]")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid course module code");
        }
        return code;
    }

    private String normalizeRegistrationNumber(String raw) {
        String number = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (!number.matches("[A-Z]{2}/[0-9]{4}/(00[1-9]|0[1-9][0-9]|[12][0-9]{2}|300)")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid student registration number");
        }
        return number;
    }

    private ExaminationSessionResponse toSessionResponse(ExaminationSession session) {
        return new ExaminationSessionResponse(session.getId(), session.getModule().getModuleCode(),
                session.getModule().getModuleName(), session.getExaminationAcademicYear(),
                session.getSemester(), session.getAttendanceStatus(),
                session.getAttendanceCompletedBy() == null ? null
                        : session.getAttendanceCompletedBy().getUsername(),
                session.getAttendanceCompletedAt());
    }

    private ExaminationCandidatesResponse candidateResponse(
            ExaminationSession session, List<EligibleCandidate> roster) {
        Map<Long, AttendanceStatus> byOriginal = new HashMap<>();
        for (ExaminationAttempt attempt : attempts.findByExaminationSession_IdOrderByIdAsc(session.getId())) {
            byOriginal.put(attempt.getStudentModuleRegistration().getId(), attempt.getAttendanceStatus());
        }
        List<Candidate> candidates = roster.stream().map(item -> new Candidate(
                item.student().getRegistrationNumber(), item.student().getNameWithInitials(),
                item.student().getFullName(), item.source(),
                byOriginal.getOrDefault(item.original().getId(), AttendanceStatus.NOT_RECORDED))).toList();
        return new ExaminationCandidatesResponse(toSessionResponse(session), candidates);
    }

    private boolean hasConstraint(Throwable error, String name) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && name.equals(violation.getConstraintName())) return true;
        }
        return false;
    }

    private record EligibleCandidate(StudentModuleRegistration original, Student student,
                                     RepeatMedicalRegistration registration, CandidateSource source) { }
    private record RequestedAttendance(String registrationNumber, AttendanceStatus status) { }
    private record AttemptPlan(ExaminationAttempt existing, short number, AttemptType type) { }
    private record PlannedAttendance(EligibleCandidate candidate, AttendanceStatus status,
                                     AttemptPlan plan) { }
}
