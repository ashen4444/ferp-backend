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
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class StudentImportService {


    private final StudentFileValidationService validationService;
    private final StudentRepository studentRepository;
    private final DegreeProgrammeRepository programmeRepository;

    public StudentImportService(
            StudentFileValidationService validationService,
            StudentRepository studentRepository,
            DegreeProgrammeRepository programmeRepository) {

        this.validationService = validationService;
        this.studentRepository = studentRepository;
        this.programmeRepository = programmeRepository;
    }

    @Transactional(rollbackFor = IOException.class)
    public StudentImportResult confirmImport(
            MultipartFile file,
            Long degreeProgrammeId,
            String intakeAcademicYear) throws IOException {

        // Validate the selected degree programme.

        if (degreeProgrammeId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Degree programme is required"
            );
        }

        // Lock the programme during validation and insertion.

        DegreeProgramme programme = programmeRepository
                .findByIdForUpdate(degreeProgrammeId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Degree programme not found"
                ));

        // Revalidate the uploaded CSV or Excel file.

        StudentImportValidationService.StudentImportPreview preview =
                validationService.validateFile(
                        file,
                        degreeProgrammeId,
                        intakeAcademicYear
                );

        if (!preview.valid()) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Uploaded file contains validation errors. "
                            + "Correct the file and preview it again."
            );
        }

        // Convert validated rows into Student entities.

        List<Student> students = new ArrayList<>();

        for (StudentImportValidationService.StudentPreviewRow previewRow
                : preview.rows()) {

            StudentImportRow row = previewRow.student();

            Student student = new Student();

            student.setRegistrationNumber(
                    row.registrationNumber().strip()
            );

            student.setNameWithInitials(
                    row.nameWithInitials().strip()
            );

            student.setFullName(
                    row.fullName().strip()
            );

            student.setUniversityEmail(
                    row.universityEmail()
                            .strip()
                            .toLowerCase(Locale.ROOT)
            );

            student.setPhoneNumber(
                    row.phoneNumber().strip()
            );

            student.setDegreeProgramme(programme);

            student.setIntakeAcademicYear(
                    intakeAcademicYear.strip()
            );

            student.setFourthYearDisplayEnabled(false);

            students.add(student);
        }

        // Insert the complete batch in one transaction.

        try {
            studentRepository.saveAllAndFlush(students);

        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Student import conflicts with existing database records",
                    exception
            );
        }

        return new StudentImportResult(
                students.size(),
                programme.getId(),
                programme.getProgrammeName(),
                intakeAcademicYear
        );
    }

    public record StudentImportResult(
            int insertedCount,
            Long degreeProgrammeId,
            String degreeProgrammeName,
            String intakeAcademicYear
    ) {
    }
}
