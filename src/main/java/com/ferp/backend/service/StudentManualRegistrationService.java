package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.entity.Student;
import com.ferp.backend.repository.DegreeProgrammeRepository;
import com.ferp.backend.repository.StudentRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;

@Service
public class StudentManualRegistrationService {

    private final StudentDataValidator dataValidator;
    private final DegreeProgrammeRepository programmeRepository;
    private final StudentRepository studentRepository;

    public StudentManualRegistrationService(
            StudentDataValidator dataValidator,
            DegreeProgrammeRepository programmeRepository,
            StudentRepository studentRepository) {

        this.dataValidator = dataValidator;
        this.programmeRepository = programmeRepository;
        this.studentRepository = studentRepository;
    }

    @Transactional
    public StudentRegistrationResult registerStudent(
            StudentImportRow row,
            Long degreeProgrammeId,
            String intakeAcademicYear) {

        // Check required request information.

        if (row == null || degreeProgrammeId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Student information and degree programme are required"
            );
        }

        // Find the selected degree programme.

        DegreeProgramme programme = programmeRepository
                .findByIdForUpdate(degreeProgrammeId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Degree programme not found"
                ));

        // Apply the same student validation rules
        // already used by CSV and Excel imports.

        List<String> errors = dataValidator.validate(
                row,
                programme,
                intakeAcademicYear
        );

        if (!errors.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    String.join("; ", errors)
            );
        }

        // Normalize values after successful validation.

        String registrationNumber =
                row.registrationNumber().strip();

        String universityEmail =
                row.universityEmail()
                        .strip()
                        .toLowerCase(Locale.ROOT);

        String phoneNumber =
                row.phoneNumber().strip();

        // Check for existing student records.

        if (studentRepository.existsByRegistrationNumber(
                registrationNumber)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Registration number already exists"
            );
        }

        if (studentRepository.existsByUniversityEmailIgnoreCase(
                universityEmail)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "University email already exists"
            );
        }

        if (studentRepository.existsByPhoneNumber(
                phoneNumber)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Phone number already exists"
            );
        }

        // Create the student entity.

        Student student = new Student();

        student.setRegistrationNumber(registrationNumber);
        student.setNameWithInitials(
                row.nameWithInitials().strip()
        );
        student.setFullName(
                row.fullName().strip()
        );
        student.setUniversityEmail(universityEmail);
        student.setPhoneNumber(phoneNumber);

        student.setDegreeProgramme(programme);
        student.setIntakeAcademicYear(
                intakeAcademicYear.strip()
        );

        student.setFourthYearDisplayEnabled(false);

        // Save the student in PostgreSQL.

        try {
            student = studentRepository.saveAndFlush(student);

        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Student information conflicts with an existing record",
                    exception
            );
        }

        // Return the registration result.

        return new StudentRegistrationResult(
                student.getId(),
                student.getRegistrationNumber(),
                student.getFullName(),
                student.getUniversityEmail(),
                programme.getId(),
                intakeAcademicYear
        );
    }

    public record StudentRegistrationResult(
            Long studentId,
            String registrationNumber,
            String fullName,
            String universityEmail,
            Long degreeProgrammeId,
            String intakeAcademicYear
    ) {
    }
}

