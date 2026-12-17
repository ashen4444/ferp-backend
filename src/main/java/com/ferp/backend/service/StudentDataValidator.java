
package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.entity.DegreeProgramme;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Component
public class StudentDataValidator {

    public List<String> validate(
            StudentImportRow row,
            DegreeProgramme programme,
            String intakeAcademicYear) {

        Objects.requireNonNull(row, "Student row is required");
        Objects.requireNonNull(programme, "Degree programme is required");

        List<String> errors = new ArrayList<>();

        String registration = clean(row.registrationNumber());
        String name = clean(row.nameWithInitials());
        String fullName = clean(row.fullName());
        String email = clean(row.universityEmail())
                .toLowerCase(Locale.ROOT);
        String phone = clean(row.phoneNumber());
        String intake = clean(intakeAcademicYear);

        // Validate selected academic intake

        boolean validIntake = intake.matches("[0-9]{4}/[0-9]{4}");

        if (validIntake) {
            int startYear = Integer.parseInt(intake.substring(0, 4));
            int endYear = Integer.parseInt(intake.substring(5, 9));

            validIntake = endYear == startYear + 1;
        }

        if (!validIntake) {
            errors.add("Invalid intake academic year");
        }

        // Validate registration number

        boolean validRegistration = registration.matches(
                "^[A-Z]{2}/[0-9]{4}/(00[1-9]|0[1-9][0-9]|[12][0-9]{2}|300)$"
        );

        if (!validRegistration) {
            errors.add("Invalid student registration number");
        } else {

            String prefix = registration.substring(0, 2);
            String year = registration.substring(3, 7);

            if (!prefix.equals(programme.getRegistrationPrefix())) {
                errors.add(
                        "Registration prefix does not match the selected degree programme"
                );
            }

            if (validIntake && !year.equals(intake.substring(0, 4))) {
                errors.add(
                        "Registration year does not match the selected intake"
                );
            }
        }

        // Validate names

        if (name.isBlank() || name.length() > 150) {
            errors.add(
                    "Name with initials is required and must not exceed 150 characters"
            );
        }

        if (fullName.isBlank() || fullName.length() > 200) {
            errors.add(
                    "Full name is required and must not exceed 200 characters"
            );
        }

        // Validate university email

        if (!email.matches(
                "^[a-z0-9._%+-]+@stu\\.kln\\.ac\\.lk$"
        )) {
            errors.add("Invalid university email address");
        }

        // Validate phone number

        if (!phone.matches("^07[0-9]{8}$")) {
            errors.add("Invalid phone number");
        }

        return errors;
    }

    private String clean(String value) {
        return value == null ? "" : value.strip();
    }
}

