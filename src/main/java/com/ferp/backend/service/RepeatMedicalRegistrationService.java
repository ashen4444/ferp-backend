package com.ferp.backend.service;

import com.ferp.backend.dto.PreviousExaminationAttemptResponse;
import com.ferp.backend.dto.RepeatMedicalRegistrationRequest;
import com.ferp.backend.dto.RepeatMedicalRegistrationResponse;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.ExaminationSession;
import com.ferp.backend.entity.RepeatMedicalRegistration;
import com.ferp.backend.entity.RepeatMedicalRegistration.RegistrationStatus;
import com.ferp.backend.entity.RepeatMedicalRegistration.RegistrationType;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.ExaminationSessionRepository;
import com.ferp.backend.repository.RepeatMedicalRegistrationRepository;
import com.ferp.backend.repository.StudentModuleRegistrationRepository;
import com.ferp.backend.repository.StudentRepository;
import com.ferp.backend.repository.UserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class RepeatMedicalRegistrationService {

    private final StudentRepository students;
    private final CourseModuleRepository modules;
    private final StudentModuleRegistrationRepository originals;
    private final ExaminationSessionRepository sessions;
    private final RepeatMedicalRegistrationRepository registrations;
    private final ExaminationAttemptRepository attempts;
    private final UserRepository users;

    public RepeatMedicalRegistrationService(
            StudentRepository students,
            CourseModuleRepository modules,
            StudentModuleRegistrationRepository originals,
            ExaminationSessionRepository sessions,
            RepeatMedicalRegistrationRepository registrations,
            ExaminationAttemptRepository attempts,
            UserRepository users) {
        this.students = students;
        this.modules = modules;
        this.originals = originals;
        this.sessions = sessions;
        this.registrations = registrations;
        this.attempts = attempts;
        this.users = users;
    }

    @Transactional
    public List<RepeatMedicalRegistrationResponse> create(
            RepeatMedicalRegistrationRequest request, String staffUsername) {
        ValidatedRequest data = validate(request);
        User staff = requireJuniorStaff(staffUsername);
        Student found = requireStudent(data.registrationNumber());
        // Serialize requests for one student before checking application duplicates.
        Student student = students.findByIdForUpdate(found.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found"));

        List<SelectedModule> selected = new ArrayList<>();
        for (RequestedModule item : data.modules()) {
            CourseModule module = modules.findByModuleCode(item.code())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Course module not found: " + item.code()));
            selected.add(new SelectedModule(module.getModuleId(), item));
        }
        // Match the established module lock order used by registration updates.
        selected.sort(Comparator.comparing(SelectedModule::id));

        List<ResolvedModule> resolved = new ArrayList<>();
        for (SelectedModule item : selected) {
            CourseModule module = modules.findByIdForUpdate(item.id())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Course module not found: " + item.request().code()));
            if (!item.request().code().equals(module.getModuleCode())) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found: " + item.request().code());
            }
            if (!data.semester().equals(module.getSemester())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Course module semester does not match examination semester: " + module.getModuleCode());
            }
            List<StudentModuleRegistration> matches = originals
                    .findByAnnualRegistration_Student_IdAndModule_ModuleIdAndRegistrationStatus(
                            student.getId(), module.getModuleId(),
                            StudentModuleRegistration.RegistrationStatus.ACTIVE);
            if (matches.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Student has no active original registration for " + module.getModuleCode());
            }
            if (matches.size() != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Multiple active original registrations for " + module.getModuleCode());
            }
            resolved.add(new ResolvedModule(module, matches.getFirst(), item.request().type()));
        }

        List<RepeatMedicalRegistrationResponse> result = new ArrayList<>();
        for (ResolvedModule item : resolved) {
            ExaminationSession session = sessions.findByModuleAndYearForUpdate(
                    item.module().getModuleId(), data.academicYear()).orElse(null);
            if (session == null) {
                session = new ExaminationSession();
                session.setModule(item.module());
                session.setExaminationAcademicYear(data.academicYear());
                session.setSemester(data.semester());
                session.setAttendanceStatus(ExaminationSession.AttendanceStatus.NOT_COMPLETED);
                session.setCreatedBy(staff);
                try {
                    session = sessions.saveAndFlush(session);
                } catch (DataIntegrityViolationException error) {
                    if (hasConstraint(error, "uq_examination_session_module_year")) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Examination session was created concurrently; retry the registration", error);
                    }
                    throw error;
                }
            } else if (!data.semester().equals(session.getSemester())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Existing examination session has a different semester for "
                                + item.module().getModuleCode());
            }
            if (session.getAttendanceStatus() == ExaminationSession.AttendanceStatus.COMPLETED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Examination attendance is already completed for " + item.module().getModuleCode());
            }
            if (registrations.findByExaminationSession_IdAndStudentModuleRegistration_Id(
                    session.getId(), item.original().getId()).isPresent()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Repeat/medical registration already exists for " + item.module().getModuleCode());
            }
            RepeatMedicalRegistration registration = new RepeatMedicalRegistration();
            registration.setStudentModuleRegistration(item.original());
            registration.setExaminationSession(session);
            registration.setRegistrationType(item.type());
            registration.setRegistrationStatus(RegistrationStatus.REGISTERED);
            registration.setCreatedBy(staff);
            try {
                registration = registrations.saveAndFlush(registration);
            } catch (DataIntegrityViolationException error) {
                if (hasConstraint(error, "uq_repeat_medical_session_registration")) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Repeat/medical registration already exists for " + item.module().getModuleCode(),
                            error);
                }
                throw error;
            }
            result.add(toResponse(registration));
        }
        return result;
    }

    public List<RepeatMedicalRegistrationResponse> getByRegistrationNumber(String registrationNumber) {
        Student student = requireStudent(normalizeRegistrationNumber(registrationNumber));
        return registrations.findForStudent(student.getId()).stream().map(this::toResponse).toList();
    }

    public List<PreviousExaminationAttemptResponse> getPreviousAttempts(
            String registrationNumber, String moduleCode) {
        Student student = requireStudent(normalizeRegistrationNumber(registrationNumber));
        String code = normalizeModuleCode(moduleCode);
        CourseModule module = modules.findByModuleCode(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found: " + code));
        return attempts.findPreviousForStudentAndModule(student.getId(), module.getModuleId())
                .stream().map(this::toAttemptResponse).toList();
    }

    private Student requireStudent(String registrationNumber) {
        return students.findByRegistrationNumber(registrationNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found"));
    }

    private User requireJuniorStaff(String staffUsername) {
        User staff = users.findByUsername(staffUsername).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Staff account not available"));
        if (staff.getRole() != UserRole.JUNIOR_STAFF || !staff.isActive()
                || staff.isMustChangePassword()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Junior staff access required");
        }
        return staff;
    }

    private ValidatedRequest validate(RepeatMedicalRegistrationRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Registration details are required");
        }
        String number = normalizeRegistrationNumber(request.registrationNumber());
        String year = request.examinationAcademicYear() == null
                ? "" : request.examinationAcademicYear().strip();
        if (!year.matches("[0-9]{4}/[0-9]{4}")
                || Integer.parseInt(year.substring(5)) != Integer.parseInt(year.substring(0, 4)) + 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Examination academic year must be consecutive YYYY/YYYY years");
        }
        BigDecimal semesterValue = request.semester();
        if (semesterValue == null || semesterValue.stripTrailingZeros().scale() > 0
                || (semesterValue.compareTo(BigDecimal.ONE) != 0
                    && semesterValue.compareTo(BigDecimal.valueOf(2)) != 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Semester must be 1 or 2");
        }
        if (request.modules() == null || request.modules().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one course module is required");
        }
        List<RequestedModule> selected = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (RepeatMedicalRegistrationRequest.ModuleSelection item : request.modules()) {
            String code = normalizeModuleCode(item == null ? null : item.moduleCode());
            if (!seen.add(code)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Course module selected more than once: " + code);
            }
            RegistrationType type;
            try {
                type = RegistrationType.valueOf(item.registrationType());
            } catch (IllegalArgumentException | NullPointerException error) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Invalid registration type for " + code);
            }
            selected.add(new RequestedModule(code, type));
        }
        return new ValidatedRequest(number, year, semesterValue.shortValueExact(), selected);
    }

    private String normalizeRegistrationNumber(String raw) {
        String number = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (!number.matches("[A-Z]{2}/[0-9]{4}/(00[1-9]|0[1-9][0-9]|[12][0-9]{2}|300)")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid student registration number");
        }
        return number;
    }

    private String normalizeModuleCode(String raw) {
        String code = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z]{4} [1-4][12][0-9]{2}[1-9]")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid course module code");
        }
        return code;
    }

    private RepeatMedicalRegistrationResponse toResponse(RepeatMedicalRegistration registration) {
        StudentModuleRegistration original = registration.getStudentModuleRegistration();
        Student student = original.getAnnualRegistration().getStudent();
        CourseModule module = original.getModule();
        ExaminationSession session = registration.getExaminationSession();
        return new RepeatMedicalRegistrationResponse(registration.getId(),
                student.getRegistrationNumber(), student.getNameWithInitials(), student.getFullName(),
                module.getModuleCode(), module.getModuleName(), session.getExaminationAcademicYear(),
                session.getSemester(), registration.getRegistrationType(),
                registration.getRegistrationStatus(), registration.getCreatedBy().getUsername(),
                registration.getCreatedAt());
    }

    private PreviousExaminationAttemptResponse toAttemptResponse(ExaminationAttempt attempt) {
        ExaminationSession session = attempt.getExaminationSession();
        return new PreviousExaminationAttemptResponse(
                attempt.getStudentModuleRegistration().getModule().getModuleCode(),
                session.getExaminationAcademicYear(), session.getSemester(), attempt.getAttemptNumber(),
                attempt.getAttemptType(), attempt.getAttendanceStatus(), attempt.getMedicalStatus(),
                attempt.getWithheldStatus(), attempt.getMarks(), attempt.getCalculatedGrade(),
                attempt.getOfficialGrade(), attempt.getPublicationStatus());
    }

    private boolean hasConstraint(Throwable error, String name) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && name.equals(violation.getConstraintName())) return true;
        }
        return false;
    }

    private record ValidatedRequest(String registrationNumber, String academicYear,
                                    Short semester, List<RequestedModule> modules) { }
    private record RequestedModule(String code, RegistrationType type) { }
    private record SelectedModule(Long id, RequestedModule request) { }
    private record ResolvedModule(CourseModule module, StudentModuleRegistration original,
                                  RegistrationType type) { }
}
