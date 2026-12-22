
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
import java.util.Objects;

@Service
public class StudentModificationService {

    private final StudentRepository studentRepository;
    private final DegreeProgrammeRepository programmeRepository;
    private final StudentDataValidator dataValidator;

    public StudentModificationService(
            StudentRepository studentRepository,
            DegreeProgrammeRepository programmeRepository,
            StudentDataValidator dataValidator) {

        this.studentRepository = studentRepository;
        this.programmeRepository = programmeRepository;
        this.dataValidator = dataValidator;
    }

    @Transactional
    public StudentModificationResult updateStudent(
            Long studentId,
            StudentImportRow row,
            Long degreeProgrammeId,
            String intakeAcademicYear) {

        // Validate required input.

        if (studentId == null || studentId < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid student ID"
            );
        }

        if (row == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Student information is required"
            );
        }

        if (degreeProgrammeId == null || degreeProgrammeId < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid degree programme ID"
            );
        }

        // Find the existing student.

        Student student = studentRepository.findByIdForUpdate(studentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Student not found"
                ));

        // Lock the selected programme during the update.

        DegreeProgramme programme = programmeRepository
                .findByIdForUpdate(degreeProgrammeId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Degree programme not found"
                ));

        // Reuse existing student data validation.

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

        // Normalize values.

        String registrationNumber =
                row.registrationNumber().strip();

        String nameWithInitials =
                row.nameWithInitials().strip();

        String fullName =
                row.fullName().strip();

        String universityEmail = row.universityEmail()
                .strip()
                .toLowerCase(Locale.ROOT);

        String phoneNumber =
                row.phoneNumber().strip();

        String intake =
                intakeAcademicYear.strip();

        // Check duplicates only when values change.

        if (!Objects.equals(
                registrationNumber,
                student.getRegistrationNumber()
        ) && studentRepository.existsByRegistrationNumber(
                registrationNumber
        )) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Registration number already exists"
            );
        }

        if (!universityEmail.equalsIgnoreCase(
                student.getUniversityEmail()
        ) && studentRepository.existsByUniversityEmailIgnoreCase(
                universityEmail
        )) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "University email already exists"
            );
        }

        if (!Objects.equals(
                phoneNumber,
                student.getPhoneNumber()
        ) && studentRepository.existsByPhoneNumber(
                phoneNumber
        )) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Phone number already exists"
            );
        }

        // Update permitted student information.

        student.setRegistrationNumber(registrationNumber);
        student.setNameWithInitials(nameWithInitials);
        student.setFullName(fullName);
        student.setUniversityEmail(universityEmail);
        student.setPhoneNumber(phoneNumber);
        student.setDegreeProgramme(programme);
        student.setIntakeAcademicYear(intake);

        // Do not change fourthYearDisplayEnabled here.
        // That setting will have its own management workflow.

        // Save and handle database uniqueness conflicts.

        try {
            studentRepository.saveAndFlush(student);

        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Student information conflicts with an existing database record",
                    exception
            );
        }

        return new StudentModificationResult(
                student.getId(),
                student.getRegistrationNumber(),
                student.getNameWithInitials(),
                student.getFullName(),
                student.getUniversityEmail(),
                student.getPhoneNumber(),
                programme.getId(),
                student.getIntakeAcademicYear(),
                student.isFourthYearDisplayEnabled()
        );
    }

    public record StudentModificationResult(
            Long id,
            String registrationNumber,
            String nameWithInitials,
            String fullName,
            String universityEmail,
            String phoneNumber,
            Long degreeProgrammeId,
            String intakeAcademicYear,
            boolean fourthYearDisplayEnabled
    ) {
    }
}
