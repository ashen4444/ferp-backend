package com.ferp.backend.service;

import com.ferp.backend.dto.StudentAnnualRegistrationRequest;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.dto.StudentAnnualRegistrationResponse.RegisteredModule;
import com.ferp.backend.dto.StudentModuleAddDropRequest;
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
import java.util.Map;
import java.util.Set;
import java.util.HashMap;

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
        User staff = requireJuniorStaff(staffUsername);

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
        return toResponse(annual, registrations, false);
    }

    @Transactional
    public StudentAnnualRegistrationResponse addDrop(
            Long annualRegistrationId, StudentModuleAddDropRequest request,
            String staffUsername) {
        if (annualRegistrationId == null || annualRegistrationId < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid annual registration ID");
        }
        List<RequestedChange> changes = validateChanges(request);
        User staff = requireJuniorStaff(staffUsername);
        // Serializes Add/Drop requests for this registration before reading its module rows.
        StudentAnnualRegistration annual = annualRegistrations
                .findByIdForUpdate(annualRegistrationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Annual registration not found"));

        List<SelectedChange> selected = new ArrayList<>();
        for (RequestedChange change : changes) {
            CourseModule module = modules.findByModuleCode(change.code())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Course module not found: " + change.code()));
            selected.add(new SelectedChange(module.getModuleId(), change));
        }
        selected.sort(Comparator.comparing(SelectedChange::id));
        List<ResolvedChange> resolved = new ArrayList<>();
        for (SelectedChange change : selected) {
            CourseModule module = modules.findByIdForUpdate(change.id())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Course module not found: " + change.change().code()));
            if (!change.change().code().equals(module.getModuleCode())) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found: " + change.change().code());
            }
            if (module.getSemester() != 2) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Only Semester II modules can be added or dropped");
            }
            resolved.add(new ResolvedChange(module, change.change()));
        }

        List<StudentModuleRegistration> registrations = new ArrayList<>(
                moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(annualRegistrationId));
        Map<Long, StudentModuleRegistration> byModuleId = new HashMap<>();
        for (StudentModuleRegistration registration : registrations) {
            byModuleId.put(registration.getModule().getModuleId(), registration);
        }
        // Check protected examination results here when that subsystem exists.
        List<StudentModuleRegistration> changed = new ArrayList<>();
        for (ResolvedChange change : resolved) {
            CourseModule module = change.module();
            StudentModuleRegistration registration = byModuleId.get(module.getModuleId());
            if (change.change().addition()) {
                if (registration != null && registration.getRegistrationStatus() == RegistrationStatus.ACTIVE) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Course module is already active: " + module.getModuleCode());
                }
                if (registration == null) {
                    registration = new StudentModuleRegistration();
                    registration.setAnnualRegistration(annual);
                    registration.setModule(module);
                    registration.setCreatedBy(staff);
                    registrations.add(registration);
                    byModuleId.put(module.getModuleId(), registration);
                }
                registration.setRegistrationCategory(change.change().category());
                registration.setRegistrationStatus(RegistrationStatus.ACTIVE);
                module.setEverAssigned(true);
            } else {
                if (registration == null || registration.getRegistrationStatus() != RegistrationStatus.ACTIVE) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Course module is not actively registered: " + module.getModuleCode());
                }
                if (registration.getRegistrationCategory() == RegistrationCategory.COMPULSORY) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Compulsory course modules cannot be dropped");
                }
                registration.setRegistrationStatus(RegistrationStatus.DROPPED);
            }
            changed.add(registration);
        }
        annual.touch();
        annualRegistrations.saveAndFlush(annual);
        try {
            moduleRegistrations.saveAllAndFlush(changed);
        } catch (DataIntegrityViolationException error) {
            if (hasConstraint(error, "uq_student_module_registration_annual_module")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Course module is already registered in this annual registration", error);
            }
            throw error;
        }
        modules.flush();
        return toResponse(annual, registrations, false);
    }

    public StudentAnnualRegistrationResponse getById(Long id) {
        return getById(id, false);
    }

    public StudentAnnualRegistrationResponse getById(Long id, boolean includeDropped) {
        if (id == null || id < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid annual registration ID");
        }
        StudentAnnualRegistration annual = annualRegistrations.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Annual registration not found"));
        return toResponse(annual,
                moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(id),
                includeDropped);
    }

    public List<StudentAnnualRegistrationResponse> getByRegistrationNumber(
            String registrationNumber) {
        return getByRegistrationNumber(registrationNumber, false);
    }

    public List<StudentAnnualRegistrationResponse> getByRegistrationNumber(
            String registrationNumber, boolean includeDropped) {
        String number = normalizeRegistrationNumber(registrationNumber);
        if (students.findByRegistrationNumber(number).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found");
        }
        return annualRegistrations
                .findByStudent_RegistrationNumberOrderByAcademicYearDesc(number)
                .stream()
                .map(annual -> toResponse(annual,
                        moduleRegistrations.findByAnnualRegistration_IdOrderByIdAsc(
                                annual.getId()), includeDropped))
                .toList();
    }

    private List<RequestedChange> validateChanges(StudentModuleAddDropRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Add/Drop details are required");
        }
        List<StudentAnnualRegistrationRequest.ModuleSelection> additions =
                request.additions() == null ? List.of() : request.additions();
        List<StudentModuleAddDropRequest.DropSelection> drops =
                request.drops() == null ? List.of() : request.drops();
        if (additions.isEmpty() && drops.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At least one addition or drop is required");
        }
        Set<String> seen = new HashSet<>();
        List<RequestedChange> changes = new ArrayList<>();
        for (StudentAnnualRegistrationRequest.ModuleSelection addition : additions) {
            String code = normalizeModuleCode(addition == null ? null : addition.moduleCode());
            if (!seen.add(code)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Duplicate or contradictory course module operation: " + code);
            }
            RegistrationCategory category;
            try {
                category = RegistrationCategory.valueOf(addition.registrationCategory());
            } catch (IllegalArgumentException | NullPointerException error) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Invalid registration category for " + code);
            }
            changes.add(new RequestedChange(code, category, true));
        }
        for (StudentModuleAddDropRequest.DropSelection drop : drops) {
            String code = normalizeModuleCode(drop == null ? null : drop.moduleCode());
            if (!seen.add(code)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Duplicate or contradictory course module operation: " + code);
            }
            changes.add(new RequestedChange(code, null, false));
        }
        return changes;
    }

    private User requireJuniorStaff(String staffUsername) {
        User staff = users.findByUsername(staffUsername).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Staff account not available"));
        if (staff.getRole() != UserRole.JUNIOR_STAFF || !staff.isActive()
                || staff.isMustChangePassword()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Junior staff access required");
        }
        return staff;
    }

    private String normalizeModuleCode(String rawCode) {
        String code = rawCode == null ? "" : rawCode.strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z]{4} [1-4][12][0-9]{2}[1-9]")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid course module code");
        }
        return code;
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
            String code = normalizeModuleCode(item == null ? null : item.moduleCode());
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
            StudentAnnualRegistration annual, List<StudentModuleRegistration> registrations,
            boolean includeDropped) {
        List<RegisteredModule> entries = new ArrayList<>();
        int compulsory = 0;
        int optional = 0;
        int auxiliary = 0;
        int semesterI = 0;
        int semesterII = 0;
        for (StudentModuleRegistration registration : registrations) {
            CourseModule module = registration.getModule();
            if (includeDropped || registration.getRegistrationStatus() == RegistrationStatus.ACTIVE) {
                entries.add(new RegisteredModule(registration.getId(),
                        module.getModuleCode(), module.getModuleName(),
                        module.getSemester(), registration.getRegistrationCategory(),
                        registration.getRegistrationStatus(), module.getCreditValue()));
            }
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
    private record RequestedChange(String code, RegistrationCategory category, boolean addition) { }
    private record SelectedChange(Long id, RequestedChange change) { }
    private record ResolvedChange(CourseModule module, RequestedChange change) { }
}
