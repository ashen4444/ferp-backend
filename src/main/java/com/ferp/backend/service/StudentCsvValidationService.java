package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.repository.DegreeProgrammeRepository;
import com.ferp.backend.repository.StudentRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.ferp.backend.repository.StudentRepository;
import java.util.HashSet;
import java.util.Set;

@Service
public class StudentCsvValidationService {

    private final StudentCsvParser csvParser;
    private final StudentDataValidator dataValidator;
    private final DegreeProgrammeRepository programmeRepository;
    private final StudentRepository studentRepository;


    public StudentCsvValidationService(
            StudentCsvParser csvParser,
            StudentDataValidator dataValidator,
            DegreeProgrammeRepository programmeRepository,
            StudentRepository studentRepository) {

        this.csvParser = csvParser;
        this.dataValidator = dataValidator;
        this.programmeRepository = programmeRepository;
        this.studentRepository = studentRepository;
    }

    public StudentCsvPreview validateCsv(
            MultipartFile file,
            Long degreeProgrammeId,
            String intakeAcademicYear) throws IOException {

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

        StudentCsvParser.CsvParseResult parsed;

        try {
            parsed = csvParser.parse(file);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage(),
                    exception
            );
        }

        Map<String, List<Long>> registrationNumbers = new HashMap<>();
        Map<String, List<Long>> emailAddresses = new HashMap<>();
        Map<String, List<Long>> phoneNumbers = new HashMap<>();

        List<StudentPreviewRow> rows = new ArrayList<>();

        for (StudentCsvParser.CsvStudentRow csvRow : parsed.students()) {

            StudentImportRow student = csvRow.student();
            long rowNumber = csvRow.rowNumber();

            List<String> errors = new ArrayList<>(
                    dataValidator.validate(
                            student,
                            programme,
                            intakeAcademicYear
                    )
            );

            addOccurrence(
                    registrationNumbers,
                    normalizeRegistration(student.registrationNumber()),
                    rowNumber
            );

            addOccurrence(
                    emailAddresses,
                    normalizeEmail(student.universityEmail()),
                    rowNumber
            );

            addOccurrence(
                    phoneNumbers,
                    clean(student.phoneNumber()),
                    rowNumber
            );


// Check against existing PostgreSQL student records.

            rows.add(new StudentPreviewRow(
                    rowNumber,
                    student,
                    errors
            ));
        }


// Check all uploaded values against the database
// using three batch queries.

        Set<String> existingRegistrations =
                registrationNumbers.isEmpty()
                        ? Set.of()
                        : new HashSet<>(
                        studentRepository.findExistingRegistrationNumbers(
                                registrationNumbers.keySet()
                        )
                );

        Set<String> existingEmails =
                emailAddresses.isEmpty()
                        ? Set.of()
                        : new HashSet<>(
                        studentRepository.findExistingUniversityEmails(
                                emailAddresses.keySet()
                        )
                );

        Set<String> existingPhones =
                phoneNumbers.isEmpty()
                        ? Set.of()
                        : new HashSet<>(
                        studentRepository.findExistingPhoneNumbers(
                                phoneNumbers.keySet()
                        )
                );


        // Identify duplicate values across all parsed rows.


        for (StudentPreviewRow row : rows) {

            StudentImportRow student = row.student();

            String registration = normalizeRegistration(
                    student.registrationNumber());

            String email = normalizeEmail(
                    student.universityEmail());

            String phone = clean(student.phoneNumber());

            // Check duplicates within the uploaded CSV.

            checkDuplicate(
                    registrationNumbers,
                    registration,
                    "Registration number",
                    row.errors()
            );

            checkDuplicate(
                    emailAddresses,
                    email,
                    "University email",
                    row.errors()
            );

            checkDuplicate(
                    phoneNumbers,
                    phone,
                    "Phone number",
                    row.errors()
            );

            // Check duplicates against existing database records.

            if (existingRegistrations.contains(registration)) {
                row.errors().add(
                        "Registration number already exists in the database"
                );
            }

            if (existingEmails.contains(email)) {
                row.errors().add(
                        "University email already exists in the database"
                );
            }

            if (existingPhones.contains(phone)) {
                row.errors().add(
                        "Phone number already exists in the database"
                );
            }
        }

        boolean valid = parsed.errors().isEmpty()
                && rows.stream().allMatch(
                row -> row.errors().isEmpty()
        );

        List<StudentPreviewRow> safeRows = rows.stream()
                .map(row -> new StudentPreviewRow(
                        row.rowNumber(),
                        row.student(),
                        List.copyOf(row.errors())
                ))
                .toList();

        return new StudentCsvPreview(
                safeRows,
                List.copyOf(parsed.errors()),
                valid
        );
    }

    private void addOccurrence(
            Map<String, List<Long>> occurrences,
            String value,
            long rowNumber) {

        if (value.isBlank()) {
            return;
        }

        occurrences
                .computeIfAbsent(value, key -> new ArrayList<>())
                .add(rowNumber);
    }

    private void checkDuplicate(
            Map<String, List<Long>> occurrences,
            String value,
            String fieldName,
            List<String> errors) {

        List<Long> matchingRows = occurrences.get(value);

        if (matchingRows != null && matchingRows.size() > 1) {
            errors.add(
                    "Duplicate " + fieldName
                            + " in uploaded CSV records "
                            + matchingRows
            );
        }
    }

    private String clean(String value) {
        return value == null ? "" : value.strip();
    }

    private String normalizeRegistration(String value) {
        return clean(value).toUpperCase(Locale.ROOT);
    }

    private String normalizeEmail(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    public record StudentPreviewRow(
            long rowNumber,
            StudentImportRow student,
            List<String> errors
    ) {
    }

    public record StudentCsvPreview(
            List<StudentPreviewRow> rows,
            List<StudentCsvParser.CsvRowError> csvErrors,
            boolean valid
    ) {
    }
}

