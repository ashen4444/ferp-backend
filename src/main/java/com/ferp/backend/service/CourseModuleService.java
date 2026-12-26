package com.ferp.backend.service;

import com.ferp.backend.dto.CourseModuleRequest;
import com.ferp.backend.dto.CourseModuleResponse;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.repository.CourseModuleRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class CourseModuleService {

    private static final String MODULE_CODE_PATTERN =
            "^[A-Z]{4} [1-4][12][0-9]{2}[1-9]$";

    private final CourseModuleRepository repository;

    public CourseModuleService(CourseModuleRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public CourseModuleResponse createModule(CourseModuleRequest request) {
        ValidatedModule data = validate(request);
        if (repository.existsByModuleCode(data.code())) {
            throw duplicateCode();
        }

        CourseModule module = new CourseModule();
        applyData(module, data);
        return toResponse(saveModule(module));
    }

    public List<CourseModuleResponse> getModules(String search) {
        String keyword = search == null ? "" : search.strip();
        List<CourseModule> modules = keyword.isEmpty()
                ? repository.findAllByOrderByModuleCodeAsc()
                : repository.findByModuleCodeContainingIgnoreCaseOrModuleNameContainingIgnoreCaseOrderByModuleCodeAsc(
                        keyword, keyword);
        return modules.stream().map(this::toResponse).toList();
    }

    public CourseModuleResponse getModule(Long moduleId) {
        return toResponse(repository.findById(moduleId)
                .orElseThrow(this::moduleNotFound));
    }

    @Transactional
    public CourseModuleResponse updateModule(Long moduleId, CourseModuleRequest request) {
        CourseModule module = findModuleForUpdate(moduleId);
        ensureNeverAssigned(module);
        ValidatedModule data = validate(request);

        if (repository.existsByModuleCodeAndModuleIdNot(data.code(), moduleId)) {
            throw duplicateCode();
        }

        applyData(module, data);
        return toResponse(saveModule(module));
    }

    @Transactional
    public void deleteModule(Long moduleId) {
        CourseModule module = findModuleForUpdate(moduleId);
        ensureNeverAssigned(module);
        try {
            repository.delete(module);
            repository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Course module has dependent records", exception);
        }
    }

    private CourseModule findModuleForUpdate(Long moduleId) {
        return repository.findByIdForUpdate(moduleId)
                .orElseThrow(this::moduleNotFound);
    }

    private ResponseStatusException moduleNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Course module not found");
    }

    private ResponseStatusException duplicateCode() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "Course module code already exists");
    }

    private void ensureNeverAssigned(CourseModule module) {
        if (module.isEverAssigned()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Course module cannot be modified after student assignment");
        }
    }

    private ValidatedModule validate(CourseModuleRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Course module information is required");
        }

        String code = request.moduleCode() == null ? ""
                : request.moduleCode().strip().toUpperCase(Locale.ROOT);
        String name = request.moduleName() == null ? ""
                : request.moduleName().strip();

        if (!code.matches(MODULE_CODE_PATTERN)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid course module code");
        }
        if (name.isBlank() || name.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Course module name is required and must not exceed 200 characters");
        }

        short year = requiredRange(request.yearOfStudy(), 1, 4, "Year of study");
        short semester = requiredRange(request.semester(), 1, 2, "Semester");
        short credit = requiredRange(request.creditValue(), 1, 9, "Credit value");

        if (code.charAt(5) - '0' != year
                || code.charAt(6) - '0' != semester
                || code.charAt(9) - '0' != credit) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Year, semester, and credit value must match the module code");
        }

        return new ValidatedModule(code, name, year, semester, credit);
    }

    private short requiredRange(BigDecimal value, int min, int max, String label) {
        if (value == null
                || value.compareTo(BigDecimal.valueOf(min)) < 0
                || value.compareTo(BigDecimal.valueOf(max)) > 0
                || value.stripTrailingZeros().scale() > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    label + " must be a whole number from " + min + " to " + max);
        }
        return value.shortValueExact();
    }

    private void applyData(CourseModule module, ValidatedModule data) {
        module.setModuleCode(data.code());
        module.setModuleName(data.name());
        module.setYearOfStudy(data.year());
        module.setSemester(data.semester());
        module.setCreditValue(data.credit());
    }

    private CourseModule saveModule(CourseModule module) {
        try {
            return repository.saveAndFlush(module);
        } catch (DataIntegrityViolationException exception) {
            Throwable cause = exception;
            while (cause != null) {
                if (cause instanceof ConstraintViolationException violation
                        && "uq_course_modules_module_code".equals(
                                violation.getConstraintName())) {
                    throw duplicateCode();
                }
                cause = cause.getCause();
            }
            throw exception;
        }
    }

    private CourseModuleResponse toResponse(CourseModule module) {
        return new CourseModuleResponse(
                module.getModuleId(), module.getModuleCode(),
                module.getModuleName(), module.getYearOfStudy(),
                module.getSemester(), module.getCreditValue(),
                module.isEverAssigned());
    }

    private record ValidatedModule(String code, String name,
                                   short year, short semester, short credit) {
    }
}
