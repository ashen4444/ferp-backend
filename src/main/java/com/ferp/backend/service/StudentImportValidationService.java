package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.repository.DegreeProgrammeRepository;
import com.ferp.backend.repository.StudentRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class StudentImportValidationService {

    private final StudentDataValidator dataValidator;
    private final DegreeProgrammeRepository programmeRepository;
    private final StudentRepository studentRepository;

    public StudentImportValidationService(
            StudentDataValidator dataValidator,
            DegreeProgrammeRepository programmeRepository,
            StudentRepository studentRepository) {

        this.dataValidator = dataValidator;
        this.programmeRepository = programmeRepository;
        this.studentRepository = studentRepository;
    }

    public StudentImportPreview validateParsedRows(
            StudentCsvParser.CsvParseResult parsed,
            Long degreeProgrammeId,
            String intakeAcademicYear) {

        if (degreeProgrammeId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Degree programme is required"
            );
        }

        DegreeProgramme programme = programmeRepository
                .findById(degreeProgrammeId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Degree programme not found"
                ));

        Map<String, Integer> registrationCounts = new HashMap<>();
        Map<String, Integer> emailCounts = new HashMap<>();
        Map<String, Integer> phoneCounts = new HashMap<>();

        List<StudentPreviewRow> rows = new ArrayList<>();

        for (StudentCsvParser.CsvStudentRow parsedRow
                : parsed.students()) {

            StudentImportRow student = parsedRow.student();

            List<String> errors = new ArrayList<>(
                    dataValidator.validate(
                            student,
                            programme,
                            intakeAcademicYear
                    )
            );

            String registration = normalize(
                    student.registrationNumber()
            );

            String email = normalize(
                    student.universityEmail()
            ).toLowerCase(Locale.ROOT);

            String phone = normalize(
                    student.phoneNumber()
            );

            incrementCount(registrationCounts, registration);
            incrementCount(emailCounts, email);
            incrementCount(phoneCounts, phone);

            rows.add(new StudentPreviewRow(
                    parsedRow.rowNumber(),
                    student,
                    errors
            ));
        }

        Set<String> existingRegistrations =
                registrationCounts.isEmpty()
                        ? Set.of()
                        : new HashSet<>(
                        studentRepository
                                .findExistingRegistrationNumbers(
                                        registrationCounts.keySet()
                                )
                );

        Set<String> existingEmails =
                emailCounts.isEmpty()
                        ? Set.of()
                        : new HashSet<>(
                        studentRepository
                                .findExistingUniversityEmails(
                                        emailCounts.keySet()
                                )
                );

        Set<String> existingPhones =
                phoneCounts.isEmpty()
                        ? Set.of()
                        : new HashSet<>(
                        studentRepository
                                .findExistingPhoneNumbers(
                                        phoneCounts.keySet()
                                )
                );

        List<StudentPreviewRow> validatedRows = new ArrayList<>();

        for (StudentPreviewRow previewRow : rows) {

            StudentImportRow student = previewRow.student();

            List<String> errors =
                    new ArrayList<>(previewRow.errors());

            String registration = normalize(
                    student.registrationNumber()
            );

            String email = normalize(
                    student.universityEmail()
            ).toLowerCase(Locale.ROOT);

            String phone = normalize(
                    student.phoneNumber()
            );

            if (!registration.isBlank()) {

                if (registrationCounts.getOrDefault(
                        registration, 0) > 1) {

                    errors.add(
                            "Duplicate Registration number in uploaded file"
                    );
                }

                if (existingRegistrations.contains(registration)) {
                    errors.add(
                            "Registration number already exists in database"
                    );
                }
            }

            if (!email.isBlank()) {

                if (emailCounts.getOrDefault(email, 0) > 1) {
                    errors.add(
                            "Duplicate University email in uploaded file"
                    );
                }

                if (existingEmails.contains(email)) {
                    errors.add(
                            "University email already exists in database"
                    );
                }
            }

            if (!phone.isBlank()) {

                if (phoneCounts.getOrDefault(phone, 0) > 1) {
                    errors.add(
                            "Duplicate Phone number in uploaded file"
                    );
                }

                if (existingPhones.contains(phone)) {
                    errors.add(
                            "Phone number already exists in database"
                    );
                }
            }

            validatedRows.add(new StudentPreviewRow(
                    previewRow.rowNumber(),
                    student,
                    List.copyOf(errors)
            ));
        }

        boolean valid =
                !validatedRows.isEmpty()
                        && parsed.errors().isEmpty()
                        && validatedRows.stream()
                        .allMatch(row -> row.errors().isEmpty());

        return new StudentImportPreview(
                List.copyOf(validatedRows),
                List.copyOf(parsed.errors()),
                valid
        );
    }

    private void incrementCount(
            Map<String, Integer> counts,
            String value) {

        if (!value.isBlank()) {
            counts.merge(value, 1, Integer::sum);
        }
    }

    private String normalize(String value) {
        return value == null ? "" : value.strip();
    }

    public record StudentPreviewRow(
            long rowNumber,
            StudentImportRow student,
            List<String> errors
    ) {
    }

    public record StudentImportPreview(
            List<StudentPreviewRow> rows,
            List<StudentCsvParser.CsvRowError> fileErrors,
            boolean valid
    ) {
    }
}

