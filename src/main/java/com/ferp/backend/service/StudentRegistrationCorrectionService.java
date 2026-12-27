package com.ferp.backend.service;

import com.ferp.backend.dto.StudentAnnualRegistrationResponse;
import com.ferp.backend.dto.StudentModuleCorrectionRequest;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.StudentAnnualRegistration;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.StudentModuleRegistration.RegistrationCategory;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.CourseModuleRepository;
import com.ferp.backend.repository.StudentAnnualRegistrationRepository;
import com.ferp.backend.repository.StudentModuleRegistrationRepository;
import com.ferp.backend.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class StudentRegistrationCorrectionService {

    private final StudentAnnualRegistrationRepository annualRegistrations;
    private final StudentModuleRegistrationRepository moduleRegistrations;
    private final CourseModuleRepository modules;
    private final UserRepository users;
    private final StudentAnnualRegistrationService registrationService;

    public StudentRegistrationCorrectionService(
            StudentAnnualRegistrationRepository annualRegistrations,
            StudentModuleRegistrationRepository moduleRegistrations,
            CourseModuleRepository modules,
            UserRepository users,
            StudentAnnualRegistrationService registrationService) {
        this.annualRegistrations = annualRegistrations;
        this.moduleRegistrations = moduleRegistrations;
        this.modules = modules;
        this.users = users;
        this.registrationService = registrationService;
    }

    @Transactional
    public StudentAnnualRegistrationResponse correct(
            Long annualId, Long registrationId,
            StudentModuleCorrectionRequest request, String staffUsername) {
        validateIds(annualId, registrationId);
        if (request == null || (request.moduleCode() == null
                && request.registrationCategory() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At least one correction is required");
        }
        String requestedCode = request.moduleCode() == null ? null
                : normalizeModuleCode(request.moduleCode());
        RegistrationCategory requestedCategory = request.registrationCategory() == null ? null
                : parseCategory(request.registrationCategory());
        requireSeniorStaff(staffUsername);

        StudentAnnualRegistration annual = lockAnnual(annualId);
        StudentModuleRegistration initial = findOwnedRegistration(annualId, registrationId);
        Long oldModuleId = initial.getModule().getModuleId();
        Long replacementId = oldModuleId;
        if (requestedCode != null) {
            replacementId = modules.findByModuleCode(requestedCode)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Course module not found: " + requestedCode))
                    .getModuleId();
        }

        List<Long> moduleIds = new ArrayList<>(List.of(oldModuleId));
        if (!Objects.equals(replacementId, oldModuleId)) moduleIds.add(replacementId);
        moduleIds.sort(Comparator.naturalOrder());
        CourseModule oldModule = null;
        CourseModule replacement = null;
        for (Long moduleId : moduleIds) {
            CourseModule locked = modules.findByIdForUpdate(moduleId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Course module not found"));
            if (moduleId.equals(oldModuleId)) oldModule = locked;
            if (moduleId.equals(replacementId)) replacement = locked;
        }
        if (requestedCode != null && !requestedCode.equals(replacement.getModuleCode())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Course module not found: " + requestedCode);
        }

        StudentModuleRegistration registration = lockOwnedRegistration(annualId, registrationId);
        if (!oldModuleId.equals(registration.getModule().getModuleId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Registration changed during correction; please retry");
        }
        boolean moduleChanged = !oldModuleId.equals(replacementId);
        RegistrationCategory category = requestedCategory == null
                ? registration.getRegistrationCategory() : requestedCategory;
        if (!moduleChanged && category == registration.getRegistrationCategory()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The correction does not change the registration");
        }
        if (moduleChanged && moduleRegistrations
                .existsByAnnualRegistration_IdAndModule_ModuleIdAndIdNot(
                        annualId, replacementId, registrationId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Replacement course module is already registered for this annual registration");
        }

        // Future examination result dependencies must be checked here before mutation.
        oldModule.setEverAssigned(true);
        replacement.setEverAssigned(true);
        registration.setModule(replacement);
        registration.setRegistrationCategory(category);
        annual.touch();
        try {
            moduleRegistrations.saveAndFlush(registration);
            modules.flush();
        } catch (DataIntegrityViolationException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Registration correction conflicts with existing records", error);
        }
        return registrationService.getById(annualId, true);
    }

    @Transactional
    public void remove(Long annualId, Long registrationId, String staffUsername) {
        validateIds(annualId, registrationId);
        requireSeniorStaff(staffUsername);
        StudentAnnualRegistration annual = lockAnnual(annualId);
        StudentModuleRegistration initial = findOwnedRegistration(annualId, registrationId);
        Long oldModuleId = initial.getModule().getModuleId();
        CourseModule module = modules.findByIdForUpdate(oldModuleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Course module not found"));
        StudentModuleRegistration registration = lockOwnedRegistration(annualId, registrationId);
        if (!oldModuleId.equals(registration.getModule().getModuleId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Registration changed during correction; please retry");
        }

        // Future examination result dependencies must be checked here before deletion.
        module.setEverAssigned(true);
        annual.touch();
        try {
            moduleRegistrations.delete(registration);
            moduleRegistrations.flush();
            modules.flush();
        } catch (DataIntegrityViolationException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Registration has dependent records and cannot be removed", error);
        }
    }

    private void validateIds(Long annualId, Long registrationId) {
        if (annualId == null || annualId < 1 || registrationId == null || registrationId < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid annual or module registration ID");
        }
    }

    private void requireSeniorStaff(String username) {
        var user = users.findByUsername(username).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Staff account not available"));
        if (user.getRole() != UserRole.SENIOR_STAFF || !user.isActive()
                || user.isMustChangePassword()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Senior staff access required");
        }
    }

    private StudentAnnualRegistration lockAnnual(Long annualId) {
        return annualRegistrations.findByIdForUpdate(annualId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Annual registration not found"));
    }

    private StudentModuleRegistration findOwnedRegistration(Long annualId, Long registrationId) {
        StudentModuleRegistration registration = moduleRegistrations.findById(registrationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Module registration not found"));
        if (!annualId.equals(registration.getAnnualRegistration().getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Module registration not found in this annual registration");
        }
        return registration;
    }

    private StudentModuleRegistration lockOwnedRegistration(Long annualId, Long registrationId) {
        return moduleRegistrations.findByIdAndAnnualIdForUpdate(registrationId, annualId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Module registration not found in this annual registration"));
    }

    private String normalizeModuleCode(String raw) {
        String code = raw.strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z]{4} [1-4][12][0-9]{2}[1-9]")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid course module code");
        }
        return code;
    }

    private RegistrationCategory parseCategory(String raw) {
        try {
            return RegistrationCategory.valueOf(raw);
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid registration category");
        }
    }
}
