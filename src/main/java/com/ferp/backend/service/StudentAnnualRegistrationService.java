package com.ferp.backend.service;

import com.ferp.backend.dto.StudentAnnualRegistrationRequest;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse.RegisteredModule;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentAnnualRegistration;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.StudentModuleRegistration.RegistrationCategory;
import com.ferp.backend.entity.StudentModuleRegistration.RegistrationStatus;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.StudentAnnualRegistrationRepository;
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
public class StudentAnnualRegistrationService {

    private final StudentRepository students;
    private final CourseModuleRepository modules;
    private final StudentAnnualRegistrationRepository annualRegistrations;
    private final StudentModuleRegistrationRepository moduleRegistrations;
    private final UserRepository users;

    public StudentAnnualRegistrationService(
            StudentRepository students,
            CourseModuleRepository modules,
            StudentAnnualRegistrationRepository annualRegistrations,
            StudentModuleRegistrationRepository moduleRegistrations,
            UserRepository users) {
        this.students = students;
        this.modules = modules;
        this.annualRegistrations = annualRegistrations;
        this.moduleRegistrations = moduleRegistrations;
        this.users = users;
    }

    @Transactional
    public StudentAnnualRegistrationResponse create(
            StudentAnnualRegistrationRequest request, String staffUsername) {
        ValidatedRequest data = validate(request);
        User staff = users.findByUsername(staffUsername).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Staff account not available"));
        if (staff.getRole() != UserRole.JUNIOR_STAFF || !staff.isActive()
                || staff.isMustChangePassword()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Junior staff access required");
        }

        Student found = students.findByRegistrationNumber(data.registrationNumber())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Student not found"));
        // Serializes registrations for the same student and academic year.
        Student student = students.findByIdForUpdate(found.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Student not found"));
        if (annualRegistrations.existsByStudent_IdAndAcademicYear(
                student.getId(), data.academicYear())) {
            throw duplicateAnnualRegistration();
        }

        List<SelectedModule> selected = new ArrayList<>();
        for (ValidatedModule selection : data.modules()) {
            CourseModule module = modules.findByModuleCode(selection.code())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Course module not found: " + selection.code()));
            selected.add(new SelectedModule(module.getModuleId(), selection));
        }
        // Match the order used by module update/delete to avoid lock inversions.
        selected.sort(Comparator.comparing(SelectedModule::id));
        List<ResolvedModule> resolved = new ArrayList<>();
        for (SelectedModule selection : selected) {
            CourseModule module = modules.findByIdForUpdate(selection.id())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Course module not found: " + selection.selection().code()));
            if (!selection.selection().code().equals(module.getModuleCode())) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found: " + selection.selection().code());
            }
            resolved.add(new ResolvedModule(module, selection.selection().category()));
        }

        StudentAnnualRegistration annual = new StudentAnnualRegistration();
        annual.setStudent(student);
        annual.setAcademicYear(data.academicYear());
        annual.setAcademicLevel(data.academicLevel());
        annual.setCreatedBy(staff);
        try {
            annual = annualRegistrations.saveAndFlush(annual);
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uq_student_annual_registration_student_year")) {
                throw duplicateAnnualRegistration();
            }
            throw exception;
        }

        List<StudentModuleRegistration> registrations = new ArrayList<>();
        for (ResolvedModule item : resolved) {
            StudentModuleRegistration registration = new StudentModuleRegistration();
            registration.setAnnualRegistration(annual);
            registration.setModule(item.module());
            registration.setRegistrationCategory(item.category());
            registration.setRegistrationStatus(RegistrationStatus.ACTIVE);
            registration.setCreatedBy(staff);
            registrations.add(registration);
            item.module().setEverAssigned(true);
        }
        moduleRegistrations.saveAllAndFlush(registrations);
        modules.flush();
        return toResponse(annual, registrations);
    }

    public StudentAnnualRegistrationResponse getById(Long id) {
        if (id == null || id < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid annual registration ID");
        }
        StudentAnnualRegistration annual = annualRegistrations.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Annual registration not found"));
        return toResponse(annual,
                moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(id));
    }

    public List<StudentAnnualRegistrationResponse> getByRegistrationNumber(
            String registrationNumber) {
        String number = normalizeRegistrationNumber(registrationNumber);
        if (students.findByRegistrationNumber(number).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found");
        }
        return annualRegistrations
                .findByStudent_RegistrationNumberOrderByAcademicYearDesc(number)
                .stream()
                .map(annual -> toResponse(annual,
                        moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(
                                annual.getId())))
                .toList();
    }

    private ValidatedRequest validate(StudentAnnualRegistrationRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Registration details are required");
        }
        String number = normalizeRegistrationNumber(request.registrationNumber());
        String year = request.academicYear() == null ? "" : request.academicYear().strip();
        if (!year.matches("[0-9]{4}/[0-9]{4}")
                || Integer.parseInt(year.substring(5)) !=
                Integer.parseInt(year.substring(0, 4)) + 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Academic year must be consecutive YYYY/YYYY years");
        }
        BigDecimal levelValue = request.academicLevel();
        if (levelValue == null
                || levelValue.compareTo(BigDecimal.ONE) < 0
                || levelValue.compareTo(BigDecimal.valueOf(4)) > 0
                || levelValue.stripTrailingZeros().scale() > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Academic level must be a whole number between 1 and 4");
        }
        short level = levelValue.shortValueExact();
        if (request.modules() == null || request.modules().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At least one course module is required");
        }
        List<ValidatedModule> selected = new ArrayList<>();
        Set<String> codes = new HashSet<>();
        for (StudentAnnualRegistrationRequest.ModuleSelection item : request.modules()) {
            String code = item == null || item.moduleCode() == null ? ""
                    : item.moduleCode().strip().toUpperCase(Locale.ROOT);
            if (!code.matches("[A-Z]{4} [1-4][12][0-9]{2}[1-9]")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Invalid course module code");
            }
            if (!codes.add(code)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Course module selected more than once: " + code);
            }
            RegistrationCategory category;
            try {
                category = RegistrationCategory.valueOf(item.registrationCategory());
            } catch (IllegalArgumentException | NullPointerException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Invalid registration category for " + code);
            }
            selected.add(new ValidatedModule(code, category));
        }
        return new ValidatedRequest(number, year, level, selected);
    }

    private String normalizeRegistrationNumber(String value) {
        String number = value == null ? "" : value.strip().toUpperCase(Locale.ROOT);
        if (!number.matches("[A-Z]{2}/[0-9]{4}/(00[1-9]|0[1-9][0-9]|[12][0-9]{2}|300)")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid student registration number");
        }
        return number;
    }

    private StudentAnnualRegistrationResponse toResponse(
            StudentAnnualRegistration annual, List<StudentModuleRegistration> registrations) {
        List<RegisteredModule> entries = new ArrayList<>();
        int compulsory = 0;
        int optional = 0;
        int auxiliary = 0;
        int semesterI = 0;
        int semesterII = 0;
        for (StudentModuleRegistration registration : registrations) {
            CourseModule module = registration.getModule();
            entries.add(new RegisteredModule(module.getModuleCode(), module.getModuleName(),
                    module.getSemester(), registration.getRegistrationCategory(),
                    registration.getRegistrationStatus(), module.getCreditValue()));
            if (registration.getRegistrationStatus() != RegistrationStatus.ACTIVE) {
                continue;
            }
            int credits = module.getCreditValue();
            switch (registration.getRegistrationCategory()) {
                case COMPULSORY -> compulsory += credits;
                case OPTIONAL -> optional += credits;
                case AUXILIARY -> auxiliary += credits;
            }
            if (module.getSemester() == 1) semesterI += credits;
            if (module.getSemester() == 2) semesterII += credits;
        }
        Student student = annual.getStudent();
        return new StudentAnnualRegistrationResponse(annual.getId(),
                student.getRegistrationNumber(), student.getNameWithInitials(),
                student.getFullName(), annual.getAcademicYear(), annual.getAcademicLevel(),
                entries, compulsory, optional, auxiliary,
                compulsory + optional + auxiliary, semesterI, semesterII);
    }

    private boolean hasConstraint(Throwable error, String name) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && name.equals(violation.getConstraintName())) return true;
        }
        return false;
    }

    private ResponseStatusException duplicateAnnualRegistration() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "Annual registration already exists for this student and academic year");
    }

    private record ValidatedRequest(String registrationNumber, String academicYear,
                                    Short academicLevel, List<ValidatedModule> modules) { }
    private record ValidatedModule(String code, RegistrationCategory category) { }
    private record SelectedModule(Long id, ValidatedModule selection) { }
    private record ResolvedModule(CourseModule module, RegistrationCategory category) { }
}
