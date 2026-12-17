package com.ferp.backend.service;

import com.ferp.backend.dto.DegreeProgrammeRequest;
import com.ferp.backend.dto.DegreeProgrammeResponse;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.repository.DegreeProgrammeRepository;
import com.ferp.backend.repository.StudentRepository;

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
public class DegreeProgrammeService {

    private final DegreeProgrammeRepository repository;
    private final StudentRepository studentRepository;

    public DegreeProgrammeService(
            DegreeProgrammeRepository repository,
            StudentRepository studentRepository) {

        this.repository = repository;
        this.studentRepository = studentRepository;
    }

    @Transactional
    public DegreeProgrammeResponse createProgramme(
            DegreeProgrammeRequest request) {

        ValidatedProgramme data = validate(request);

        checkDuplicates(data, null);

        DegreeProgramme programme = new DegreeProgramme();

        applyData(programme, data);

        return toResponse(saveProgramme(programme));
    }

    public List<DegreeProgrammeResponse> getProgrammes(
            String search) {

        List<DegreeProgramme> programmes;

        if (search == null || search.isBlank()) {
            programmes = repository.findAll();
        } else {
            String keyword = search.strip();

            programmes = repository
                    .findByProgrammeCodeContainingIgnoreCaseOrProgrammeNameContainingIgnoreCase(
                            keyword, keyword);
        }

        return programmes.stream()
                .map(this::toResponse)
                .toList();
    }

    public DegreeProgrammeResponse getProgramme(Long id) {
        return toResponse(findProgramme(id));
    }

    @Transactional
    public DegreeProgrammeResponse updateProgramme(
            Long id, DegreeProgrammeRequest request) {

        DegreeProgramme programme = findProgrammeForUpdate(id);
        ensureNoStudentsAssigned(id);

        ValidatedProgramme data = validate(request);

        checkDuplicates(data, id);

        applyData(programme, data);

        return toResponse(saveProgramme(programme));
    }

    @Transactional
    public void deleteProgramme(Long id) {

        DegreeProgramme programme = findProgrammeForUpdate(id);
        ensureNoStudentsAssigned(id);

        repository.delete(programme);
    }

    private DegreeProgramme findProgramme(Long id) {

        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Degree programme not found"));
    }

    private ValidatedProgramme validate(
            DegreeProgrammeRequest request) {

        String code = request.programmeCode() == null
                ? "" : request.programmeCode().strip();

        String name = request.programmeName() == null
                ? "" : request.programmeName().strip();

        String prefix = request.registrationPrefix() == null
                ? "" : request.registrationPrefix().strip();

        BigDecimal duration = request.durationYears();

        if (!code.matches("[A-Za-z]{2,4}")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Programme code must contain 2 to 4 English letters");
        }

        if (name.isBlank() || name.length() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Programme name is required and must not exceed 100 characters");
        }

        if (!prefix.matches("[A-Za-z]{2}")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Registration prefix must contain exactly 2 English letters");
        }

        if (duration == null ||
                (duration.compareTo(BigDecimal.valueOf(3)) != 0 &&
                        duration.compareTo(BigDecimal.valueOf(4)) != 0)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Programme duration must be 3 or 4 years");
        }

        return new ValidatedProgramme(
                code.toUpperCase(Locale.ROOT),
                name,
                duration.shortValueExact(),
                prefix.toUpperCase(Locale.ROOT)
        );
    }

    private void checkDuplicates(
            ValidatedProgramme data, Long currentId) {

        boolean codeExists;
        boolean prefixExists;

        if (currentId == null) {

            codeExists = repository.existsByProgrammeCode(
                    data.code());

            prefixExists = repository.existsByRegistrationPrefix(
                    data.prefix());

        } else {

            codeExists = repository.existsByProgrammeCodeAndIdNot(
                    data.code(), currentId);

            prefixExists = repository.existsByRegistrationPrefixAndIdNot(
                    data.prefix(), currentId);
        }

        if (codeExists) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Programme code already exists");
        }

        if (prefixExists) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Registration prefix already exists");
        }
    }

    private void applyData(
            DegreeProgramme programme,
            ValidatedProgramme data) {

        programme.setProgrammeCode(data.code());
        programme.setProgrammeName(data.name());
        programme.setDurationYears(data.duration());
        programme.setRegistrationPrefix(data.prefix());
    }

    private DegreeProgramme saveProgramme(
            DegreeProgramme programme) {

        try {
            return repository.saveAndFlush(programme);

        } catch (DataIntegrityViolationException exception) {

            Throwable cause = exception;

            while (cause != null) {

                if (cause instanceof ConstraintViolationException violation) {

                    String constraint = violation.getConstraintName();

                    if ("uq_degree_programme_code".equals(constraint)) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Programme code already exists");
                    }

                    if ("uq_registration_prefix".equals(constraint)) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Registration prefix already exists");
                    }
                }

                cause = cause.getCause();
            }

            throw exception;
        }
    }

    private DegreeProgrammeResponse toResponse(
            DegreeProgramme programme) {

        return new DegreeProgrammeResponse(
                programme.getId(),
                programme.getProgrammeCode(),
                programme.getProgrammeName(),
                programme.getDurationYears(),
                programme.getRegistrationPrefix(),
                programme.getCreatedAt(),
                programme.getUpdatedAt()
        );
    }

    private record ValidatedProgramme(
            String code,
            String name,
            Short duration,
            String prefix
    ) {
    }

    private void ensureNoStudentsAssigned(Long programmeId) {

        if (studentRepository.existsByDegreeProgramme_Id(programmeId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Degree programme cannot be modified because students are registered under it"
            );
        }
    }

    private DegreeProgramme findProgrammeForUpdate(Long id) {

        return repository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Degree programme not found"
                ));
    }
}

