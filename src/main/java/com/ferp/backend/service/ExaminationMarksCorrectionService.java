package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationCandidatesResponse;
import com.ferp.backend.dto.ExaminationMarksCorrectionPreviewRequest;
import com.ferp.backend.dto.ExaminationMarksCorrectionPreviewResponse;
import com.ferp.backend.dto.ExaminationMarksCorrectionRequest;
import com.ferp.backend.dto.ExaminationMarksCorrectionResponse;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class ExaminationMarksCorrectionService {

    private final ExaminationSessionRepository sessions;
    private final CourseModuleRepository modules;
    private final ExaminationAttemptRepository attempts;
    private final StudentRepository students;
    private final UserRepository users;
    private final ExaminationAttendanceService attendance;
    private final ExaminationMarksImportService marksImport;
    private final ExaminationGradeCalculator grades;

    public ExaminationMarksCorrectionService(ExaminationSessionRepository sessions,
            CourseModuleRepository modules, ExaminationAttemptRepository attempts,
            StudentRepository students, UserRepository users, ExaminationAttendanceService attendance,
            ExaminationMarksImportService marksImport, ExaminationGradeCalculator grades) {
        this.sessions = sessions;
        this.modules = modules;
        this.attempts = attempts;
        this.students = students;
        this.users = users;
        this.attendance = attendance;
        this.marksImport = marksImport;
        this.grades = grades;
    }

    public ExaminationMarksCorrectionPreviewResponse preview(Long sessionId,
            ExaminationMarksCorrectionPreviewRequest request, String username) {
        requireSenior(username);
        if (request == null) throw badRequest("Correction details are required");
        String number = normalizeNumber(request.registrationNumber());
        BigDecimal proposed = requireMarks(request.proposedMarks());
        ExaminationSession session = requireSession(sessionId);
        ExaminationAttempt attempt = requireEligibleAttempt(session, number,
                attempts.findByExaminationSession_IdOrderByIdAsc(sessionId));
        var calculated = grades.calculate(proposed, attempt.getAttemptType());
        return new ExaminationMarksCorrectionPreviewResponse(sessionId, number,
                session.getModule().getModuleCode(), session.getModule().getModuleName(),
                session.getExaminationAcademicYear(), attempt.getAttemptNumber(),
                attempt.getAttemptType(), attempt.getMarks(), proposed,
                attempt.getOfficialGrade(), calculated.calculatedGrade(),
                calculated.officialGrade(), attempt.getPublicationStatus(), attempt.getWithheldStatus());
    }

    @Transactional
    public ExaminationMarksCorrectionResponse correct(Long sessionId,
            ExaminationMarksCorrectionRequest request, String username) {
        User senior = requireSenior(username);
        if (request == null) throw badRequest("Correction details are required");
        String number = normalizeNumber(request.registrationNumber());
        BigDecimal newMarks = requireMarks(request.newMarks());
        BigDecimal expected = requireMarks(request.expectedOldMarks());
        ExaminationSession session = lockSession(sessionId);
        ExaminationAttempt attempt = requireEligibleAttempt(session, number,
                attempts.findBySessionForUpdate(sessionId));
        if (attempt.getMarks().compareTo(expected) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination marks changed since the correction preview");
        }
        BigDecimal previousMarks = attempt.getMarks();
        String previousOfficialGrade = attempt.getOfficialGrade();
        if (previousMarks.compareTo(newMarks) == 0) {
            return response(sessionId, number, previousMarks, previousOfficialGrade,
                    attempt, false, senior.getUsername());
        }
        var calculated = grades.calculate(newMarks, attempt.getAttemptType());
        attempt.setMarks(newMarks);
        attempt.setCalculatedGrade(calculated.calculatedGrade());
        attempt.setOfficialGrade(calculated.officialGrade());
        attempt.setUpdatedBy(senior);
        attempt.touch();
        attempts.saveAndFlush(attempt);
        return response(sessionId, number, previousMarks, previousOfficialGrade,
                attempt, true, senior.getUsername());
    }

    private ExaminationMarksCorrectionResponse response(Long sessionId, String number,
            BigDecimal previousMarks, String previousOfficialGrade,
            ExaminationAttempt attempt, boolean changed, String username) {
        return new ExaminationMarksCorrectionResponse(sessionId, number, previousMarks,
                previousOfficialGrade, attempt.getMarks(), attempt.getCalculatedGrade(),
                attempt.getOfficialGrade(), changed, attempt.getPublicationStatus(),
                changed ? username : attempt.getUpdatedBy() == null
                        ? null : attempt.getUpdatedBy().getUsername(), attempt.getUpdatedAt());
    }

    private ExaminationAttempt requireEligibleAttempt(ExaminationSession session,
            String number, List<ExaminationAttempt> sessionAttempts) {
        if (session.getAttendanceStatus() != ExaminationSession.AttendanceStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination attendance is not completed");
        }
        Student student = students.findByRegistrationNumber(number)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Student not found"));
        List<ExaminationAttempt> matching = sessionAttempts.stream()
                .filter(item -> student.getId().equals(item.getStudentModuleRegistration()
                        .getAnnualRegistration().getStudent().getId()))
                .toList();
        if (matching.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Examination attempt not found for this session and student");
        }
        if (matching.size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Multiple examination attempts match this student and session");
        }
        ExaminationAttempt attempt = matching.getFirst();
        ExaminationCandidatesResponse.Candidate candidate = attendance.getCandidates(session.getId())
                .candidates().stream().filter(item -> number.equals(item.registrationNumber()))
                .findFirst().orElse(null);
        if (candidate == null || !marksImport.matchesCandidate(session, candidate, attempt)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination attempt does not match an eligible candidate");
        }
        if (attempt.getAttendanceStatus() != ExaminationAttempt.AttendanceStatus.PRESENT
                || candidate.attendanceStatus() != ExaminationAttempt.AttendanceStatus.PRESENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only PRESENT attempts with saved marks can be corrected");
        }
        if (attempt.getMarks() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination attempt has no saved marks; use Excel import");
        }
        if (attempt.getCalculatedGrade() == null || attempt.getOfficialGrade() == null
                || attempt.getMedicalStatus() != ExaminationAttempt.MedicalStatus.NOT_APPLIED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination attempt has inconsistent result state");
        }
        try {
            var existing = grades.calculate(attempt.getMarks(), attempt.getAttemptType());
            if (!existing.calculatedGrade().equals(attempt.getCalculatedGrade())
                    || !existing.officialGrade().equals(attempt.getOfficialGrade())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Existing grades do not match saved marks and attempt rules");
            }
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Existing marks or attempt type are invalid", error);
        }
        if (attempt.getPublicationStatus() == ExaminationAttempt.PublicationStatus.PUBLISHED
                && (attempt.getPublishedBy() == null || attempt.getPublishedAt() == null)
                || attempt.getPublicationStatus() == ExaminationAttempt.PublicationStatus.UNPUBLISHED
                    && (attempt.getPublishedBy() != null || attempt.getPublishedAt() != null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination publication metadata is inconsistent");
        }
        return attempt;
    }

    private BigDecimal requireMarks(BigDecimal marks) {
        try {
            grades.validateMarks(marks);
            return marks;
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage());
        }
    }

    private String normalizeNumber(String value) {
        String number = value == null ? "" : value.strip().toUpperCase(Locale.ROOT);
        if (!number.matches("[A-Z]{2}/[0-9]{4}/(00[1-9]|0[1-9][0-9]|[12][0-9]{2}|300)")) {
            throw badRequest("Invalid student registration number");
        }
        return number;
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
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination session does not match its course module");
        }
        return session;
    }

    private User requireSenior(String username) {
        User staff = users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Staff account not available"));
        if (staff.getRole() != UserRole.SENIOR_STAFF || !staff.isActive()
                || staff.isMustChangePassword()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Senior staff access required");
        }
        return staff;
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
