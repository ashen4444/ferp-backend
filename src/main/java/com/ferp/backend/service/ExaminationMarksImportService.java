package com.ferp.backend.service;

import com.ferp.backend.dto.ExaminationCandidatesResponse;
import com.ferp.backend.dto.ExaminationMarksPreviewResponse;
import com.ferp.backend.dto.ExaminationMarksRowsRequest;
import com.ferp.backend.dto.ExaminationMarksSaveResponse;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.entity.RepeatMedicalRegistration;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.exception.ExaminationMarksValidationException;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.ExaminationSessionRepository;
import com.ferp.backend.repository.StudentRepository;
import com.ferp.backend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class ExaminationMarksImportService {

    private final ExaminationMarksExcelParser parser;
    private final ExaminationGradeCalculator grades;
    private final ExaminationAttendanceService attendance;
    private final ExaminationSessionRepository sessions;
    private final CourseModuleRepository modules;
    private final ExaminationAttemptRepository attempts;
    private final StudentRepository students;
    private final UserRepository users;

    public ExaminationMarksImportService(ExaminationMarksExcelParser parser,
            ExaminationGradeCalculator grades, ExaminationAttendanceService attendance,
            ExaminationSessionRepository sessions, CourseModuleRepository modules,
            ExaminationAttemptRepository attempts, StudentRepository students,
            UserRepository users) {
        this.parser = parser;
        this.grades = grades;
        this.attendance = attendance;
        this.sessions = sessions;
        this.modules = modules;
        this.attempts = attempts;
        this.students = students;
        this.users = users;
    }

    public byte[] template(Long sessionId, String staffUsername) {
        requireJuniorStaff(staffUsername);
        requireSession(sessionId);
        return parser.template();
    }

    public ExaminationMarksPreviewResponse preview(Long sessionId, MultipartFile file,
            String staffUsername) {
        requireJuniorStaff(staffUsername);
        ExaminationSession session = requireSession(sessionId);
        List<SubmittedRow> rows;
        try {
            rows = parser.parse(file).stream().map(row -> new SubmittedRow(row.rowNumber(),
                    row.registrationNumber(), row.marks(), row.errors())).toList();
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage(), error);
        }
        return validateRows(context(session, false), rows).preview();
    }

    public ExaminationMarksPreviewResponse validateEdited(Long sessionId,
            ExaminationMarksRowsRequest request, String staffUsername) {
        requireJuniorStaff(staffUsername);
        ExaminationSession session = requireSession(sessionId);
        return validateRows(context(session, false), submittedRows(request)).preview();
    }

    @Transactional
    public ExaminationMarksSaveResponse save(Long sessionId, ExaminationMarksRowsRequest request,
            String staffUsername) {
        User staff = requireJuniorStaff(staffUsername);
        ExaminationSession session = lockSession(sessionId);
        ValidatedBatch batch = validateRows(context(session, true), submittedRows(request));
        if (!batch.preview().canSave()) {
            throw new ExaminationMarksValidationException(
                    batch.conflict() ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST,
                    batch.preview());
        }
        for (PendingMark item : batch.marks()) {
            ExaminationAttempt attempt = item.attempt();
            attempt.setMarks(item.marks());
            attempt.setCalculatedGrade(item.calculatedGrade());
            attempt.setOfficialGrade(item.officialGrade());
            attempt.setUpdatedBy(staff);
            attempt.touch();
            attempts.saveAndFlush(attempt);
        }
        return new ExaminationMarksSaveResponse(session.getId(), batch.marks().size(), "UNPUBLISHED");
    }

    private List<SubmittedRow> submittedRows(ExaminationMarksRowsRequest request) {
        if (request == null || request.rows() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Marks rows are required");
        }
        return request.rows().stream().map(row -> row == null
                ? new SubmittedRow(0, "", "", List.of("Empty marks row"))
                : new SubmittedRow(row.rowNumber(), row.registrationNumber(), row.marks(), List.of()))
                .toList();
    }

    private ValidationContext context(ExaminationSession session, boolean forSave) {
        if (session.getAttendanceStatus() != ExaminationSession.AttendanceStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Examination attendance must be completed before processing marks");
        }
        List<ExaminationAttempt> sessionAttempts = forSave
                ? attempts.findBySessionForUpdate(session.getId())
                : attempts.findByExaminationSession_IdOrderByIdAsc(session.getId());
        Map<String, ExaminationAttempt> byStudent = new HashMap<>();
        Set<String> duplicateAttempts = new HashSet<>();
        for (ExaminationAttempt attempt : sessionAttempts) {
            String number = attempt.getStudentModuleRegistration().getAnnualRegistration()
                    .getStudent().getRegistrationNumber();
            if (byStudent.putIfAbsent(number, attempt) != null) duplicateAttempts.add(number);
        }
        Map<String, ExaminationCandidatesResponse.Candidate> candidates = new HashMap<>();
        for (ExaminationCandidatesResponse.Candidate candidate
                : attendance.getCandidates(session.getId()).candidates()) {
            candidates.put(candidate.registrationNumber(), candidate);
        }
        return new ValidationContext(session, candidates, byStudent, duplicateAttempts);
    }

    private ValidatedBatch validateRows(ValidationContext context, List<SubmittedRow> submitted) {
        if (submitted.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one marks row is required");
        }
        if (submitted.size() > ExaminationMarksExcelParser.MAX_ROWS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Marks exceed the 1000-row limit");
        }
        List<ExaminationMarksPreviewResponse.Row> previewRows = new ArrayList<>();
        List<PendingMark> validMarks = new ArrayList<>();
        Set<String> submittedNumbers = new HashSet<>();
        Set<Integer> rowNumbers = new HashSet<>();
        boolean conflict = false;
        for (SubmittedRow row : submitted) {
            List<String> errors = new ArrayList<>(row.parseErrors());
            if (row.rowNumber() < 2 || !rowNumbers.add(row.rowNumber())) {
                errors.add("Excel row number must be unique and at least 2");
            }
            String number = row.registrationNumber() == null ? ""
                    : row.registrationNumber().strip().toUpperCase(Locale.ROOT);
            String name = null;
            ExaminationCandidatesResponse.Candidate candidate = context.candidates().get(number);
            if (number.isEmpty()) {
                errors.add("Student registration number is required");
            } else if (!number.matches("[A-Z]{2}/[0-9]{4}/(00[1-9]|0[1-9][0-9]|[12][0-9]{2}|300)")) {
                errors.add("Invalid student registration number");
            } else {
                if (!submittedNumbers.add(number)) errors.add("Duplicate student registration number");
                if (candidate == null) {
                    Student student = students.findByRegistrationNumber(number).orElse(null);
                    if (student == null) errors.add("Student registration number does not exist");
                    else {
                        name = student.getFullName();
                        errors.add("Student is not an eligible candidate for this examination session");
                    }
                } else {
                    name = candidate.fullName();
                }
            }

            String entered = row.marks() == null ? "" : row.marks().strip();
            BigDecimal marks = null;
            if (entered.isEmpty()) {
                errors.add("Marks are required");
            } else if (entered.length() > 32) {
                errors.add("Marks value is too long");
            } else {
                try {
                    marks = new BigDecimal(entered);
                    grades.validateMarks(marks);
                } catch (NumberFormatException error) {
                    errors.add("Marks must be a valid number");
                } catch (IllegalArgumentException error) {
                    errors.add(error.getMessage());
                }
            }

            ExaminationAttempt attempt = context.attempts().get(number);
            if (candidate != null) {
                if (candidate.attendanceStatus() != ExaminationAttempt.AttendanceStatus.PRESENT) {
                    errors.add(candidate.attendanceStatus() == ExaminationAttempt.AttendanceStatus.ABSENT
                            ? "Absent or medical-approved candidates cannot receive ordinary marks"
                            : "Attendance has not been recorded as PRESENT");
                    conflict = true;
                }
                if (context.duplicateAttempts().contains(number)) {
                    errors.add("Multiple examination attempts match this student in the session");
                    conflict = true;
                } else if (attempt == null) {
                    errors.add("Matching examination attempt is missing");
                    conflict = true;
                } else {
                    if (attempt.getAttendanceStatus() != ExaminationAttempt.AttendanceStatus.PRESENT
                            || !matchesCandidate(context.session(), candidate, attempt)) {
                        errors.add("Examination attempt does not match the eligible candidate");
                        conflict = true;
                    }
                    if (attempt.getPublicationStatus() != ExaminationAttempt.PublicationStatus.UNPUBLISHED) {
                        errors.add("Published examination results cannot be overwritten");
                        conflict = true;
                    }
                    if (attempt.getMarks() != null || attempt.getCalculatedGrade() != null
                            || attempt.getOfficialGrade() != null) {
                        errors.add("Examination marks or grades have already been saved");
                        conflict = true;
                    }
                    if (attempt.getMedicalStatus() != ExaminationAttempt.MedicalStatus.NOT_APPLIED) {
                        errors.add("Medical status conflicts with ordinary marks entry");
                        conflict = true;
                    }
                }
            }
            String calculated = null;
            String official = null;
            if (errors.isEmpty() && marks != null && attempt != null) {
                try {
                    var result = grades.calculate(marks, attempt.getAttemptType());
                    calculated = result.calculatedGrade();
                    official = result.officialGrade();
                    validMarks.add(new PendingMark(attempt, marks, calculated, official));
                } catch (IllegalArgumentException error) {
                    errors.add(error.getMessage());
                }
            }
            previewRows.add(new ExaminationMarksPreviewResponse.Row(row.rowNumber(), number, name,
                    entered, marks, calculated, official,
                    errors.isEmpty() ? ExaminationMarksPreviewResponse.ValidationStatus.VALID
                            : ExaminationMarksPreviewResponse.ValidationStatus.INVALID,
                    List.copyOf(errors)));
        }

        List<ExaminationMarksPreviewResponse.MissingCandidate> missing = new ArrayList<>();
        for (ExaminationCandidatesResponse.Candidate candidate : context.candidates().values()) {
            if (candidate.attendanceStatus() != ExaminationAttempt.AttendanceStatus.PRESENT
                    || submittedNumbers.contains(candidate.registrationNumber())) continue;
            ExaminationAttempt attempt = context.attempts().get(candidate.registrationNumber());
            if (attempt != null && hasCompleteResult(attempt)) continue;
            boolean withheld = attempt != null && (attempt.getWithheldStatus()
                    == ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION
                    || attempt.getWithheldStatus() == ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED);
            missing.add(new ExaminationMarksPreviewResponse.MissingCandidate(
                    candidate.registrationNumber(), candidate.fullName(), !withheld,
                    withheld ? "Withheld marks are not yet available"
                            : "PRESENT candidate has no submitted marks"));
        }
        missing.sort(Comparator.comparing(ExaminationMarksPreviewResponse.MissingCandidate::registrationNumber));
        boolean canSave = previewRows.stream().allMatch(row ->
                row.validationStatus() == ExaminationMarksPreviewResponse.ValidationStatus.VALID)
                && missing.stream().noneMatch(ExaminationMarksPreviewResponse.MissingCandidate::blocksSave);
        return new ValidatedBatch(new ExaminationMarksPreviewResponse(context.session().getId(),
                canSave, List.copyOf(previewRows), List.copyOf(missing)), List.copyOf(validMarks), conflict);
    }

    private boolean matchesCandidate(ExaminationSession session,
            ExaminationCandidatesResponse.Candidate candidate, ExaminationAttempt attempt) {
        if (!session.getId().equals(attempt.getExaminationSession().getId())
                || !session.getModule().getModuleId().equals(
                        attempt.getStudentModuleRegistration().getModule().getModuleId())
                || !candidate.registrationNumber().equals(attempt.getStudentModuleRegistration()
                        .getAnnualRegistration().getStudent().getRegistrationNumber())) return false;
        RepeatMedicalRegistration registration = attempt.getRepeatMedicalRegistration();
        if (candidate.source() == ExaminationCandidatesResponse.CandidateSource.INITIAL) {
            return registration == null && attempt.getAttemptNumber() == 1
                    && attempt.getAttemptType() == ExaminationAttempt.AttemptType.INITIAL
                    && session.getExaminationAcademicYear().equals(attempt.getStudentModuleRegistration()
                        .getAnnualRegistration().getAcademicYear())
                    && validHistory(session, attempt);
        }
        if (registration == null || attempt.getAttemptNumber() <= 1
                || registration.getRegistrationStatus()
                    != RepeatMedicalRegistration.RegistrationStatus.REGISTERED
                || !session.getId().equals(registration.getExaminationSession().getId())
                || !attempt.getStudentModuleRegistration().getId().equals(
                        registration.getStudentModuleRegistration().getId())) return false;
        if (candidate.source() == ExaminationCandidatesResponse.CandidateSource.MEDICAL) {
            if (registration.getRegistrationType() != RepeatMedicalRegistration.RegistrationType.MEDICAL
                    || attempt.getAttemptType() != ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP) return false;
        } else if (registration.getRegistrationType() != RepeatMedicalRegistration.RegistrationType.REPEAT
                || (attempt.getAttemptType() != ExaminationAttempt.AttemptType.ORDINARY_REPEAT
                    && attempt.getAttemptType() != ExaminationAttempt.AttemptType.WH_REPEAT)) {
            return false;
        }
        return validHistory(session, attempt);
    }

    private boolean validHistory(ExaminationSession session, ExaminationAttempt attempt) {
        List<ExaminationAttempt> history = attempts.findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(
                attempt.getStudentModuleRegistration().getId());
        if (history.size() != attempt.getAttemptNumber()) return false;
        if (history.getLast() != attempt) return false;
        String previousYear = null;
        for (int i = 0; i < history.size(); i++) {
            ExaminationAttempt item = history.get(i);
            String year = item.getExaminationSession().getExaminationAcademicYear();
            if (item.getAttemptNumber() != i + 1
                    || !item.getStudentModuleRegistration().getId()
                        .equals(attempt.getStudentModuleRegistration().getId())
                    || !item.getExaminationSession().getModule().getModuleId()
                        .equals(session.getModule().getModuleId())
                    || item.getAttendanceStatus() == ExaminationAttempt.AttendanceStatus.NOT_RECORDED
                    || year.compareTo(session.getExaminationAcademicYear()) > 0
                    || (previousYear != null && year.compareTo(previousYear) <= 0)) return false;
            if (i == 0) {
                if (item.getAttemptType() != ExaminationAttempt.AttemptType.INITIAL
                        || item.getRepeatMedicalRegistration() != null
                        || !year.equals(item.getStudentModuleRegistration().getAnnualRegistration()
                            .getAcademicYear())) return false;
            } else {
                RepeatMedicalRegistration priorRegistration = item.getRepeatMedicalRegistration();
                if (priorRegistration == null
                        || priorRegistration.getRegistrationStatus()
                            != RepeatMedicalRegistration.RegistrationStatus.REGISTERED
                        || !priorRegistration.getStudentModuleRegistration().getId()
                            .equals(item.getStudentModuleRegistration().getId())
                        || !priorRegistration.getExaminationSession().getId()
                            .equals(item.getExaminationSession().getId())) return false;
                ExaminationAttempt preceding = history.get(i - 1);
                ExaminationAttempt.AttemptType expected = priorRegistration.getRegistrationType()
                        == RepeatMedicalRegistration.RegistrationType.MEDICAL
                        ? ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP
                        : preceding.getWithheldStatus()
                            == ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED
                            ? ExaminationAttempt.AttemptType.WH_REPEAT
                            : ExaminationAttempt.AttemptType.ORDINARY_REPEAT;
                if (item.getAttemptType() != expected
                        || (expected == ExaminationAttempt.AttemptType.MEDICAL_FOLLOW_UP
                            && preceding.getMedicalStatus()
                                != ExaminationAttempt.MedicalStatus.APPROVED)) return false;
            }
            previousYear = year;
        }
        return true;
    }

    private boolean hasCompleteResult(ExaminationAttempt attempt) {
        return attempt.getMarks() != null && attempt.getCalculatedGrade() != null
                && attempt.getOfficialGrade() != null;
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

    private record SubmittedRow(int rowNumber, String registrationNumber, String marks,
                                List<String> parseErrors) { }
    private record ValidationContext(ExaminationSession session,
            Map<String, ExaminationCandidatesResponse.Candidate> candidates,
            Map<String, ExaminationAttempt> attempts, Set<String> duplicateAttempts) { }
    private record PendingMark(ExaminationAttempt attempt, BigDecimal marks,
                               String calculatedGrade, String officialGrade) { }
    private record ValidatedBatch(ExaminationMarksPreviewResponse preview,
                                  List<PendingMark> marks, boolean conflict) { }
}
