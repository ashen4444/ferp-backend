package com.ferp.backend.service;

import com.ferp.backend.entity.Student;
import com.ferp.backend.repository.StudentRepository;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class StudentRetrievalService {

    private final StudentRepository studentRepository;

    public StudentRetrievalService(
            StudentRepository studentRepository) {

        this.studentRepository = studentRepository;
    }

    @Transactional(readOnly = true)
    public StudentPageResponse getStudents(
            String search,
            Long degreeProgrammeId,
            String intakeAcademicYear,
            int page,
            int size) {

        // Validate pagination parameters.

        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must be non-negative and size must be between 1 and 100"
            );
        }

        if (degreeProgrammeId != null && degreeProgrammeId < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid degree programme ID"
            );
        }

        // Normalize optional search filters.

        String searchText = search == null
                ? ""
                : search.strip().toLowerCase(Locale.ROOT);

        String intake = intakeAcademicYear == null
                ? ""
                : intakeAcademicYear.strip();

        if (searchText.length() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Search text cannot exceed 100 characters"
            );
        }

        if (!intake.isEmpty()
                && !intake.matches("\\d{4}/\\d{4}")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid intake academic year format"
            );
        }

        // Combine the search conditions.

        Specification<Student> specification =
                (root, query, builder) -> {

                    List<Predicate> predicates =
                            new ArrayList<>();

                    if (!searchText.isEmpty()) {

                        // Escape SQL LIKE wildcard characters.

                        String escaped = searchText
                                .replace("\\", "\\\\")
                                .replace("%", "\\%")
                                .replace("_", "\\_");

                        String pattern = "%" + escaped + "%";

                        predicates.add(builder.or(
                                builder.like(
                                        builder.lower(
                                                root.get("registrationNumber")
                                        ),
                                        pattern,
                                        '\\'
                                ),
                                builder.like(
                                        builder.lower(
                                                root.get("fullName")
                                        ),
                                        pattern,
                                        '\\'
                                ),
                                builder.like(
                                        builder.lower(
                                                root.get("nameWithInitials")
                                        ),
                                        pattern,
                                        '\\'
                                )
                        ));
                    }

                    if (degreeProgrammeId != null) {

                        predicates.add(builder.equal(
                                root.get("degreeProgramme").get("id"),
                                degreeProgrammeId
                        ));
                    }

                    if (!intake.isEmpty()) {

                        predicates.add(builder.equal(
                                root.get("intakeAcademicYear"),
                                intake
                        ));
                    }

                    return builder.and(
                            predicates.toArray(new Predicate[0])
                    );
                };

        // Retrieve only the requested page.

        PageRequest pageable = PageRequest.of(
                page,
                size,
                Sort.by("registrationNumber").ascending()
        );

        Page<Student> results =
                studentRepository.findAll(
                        specification,
                        pageable
                );

        List<StudentRecord> students =
                results.getContent()
                        .stream()
                        .map(this::toStudentRecord)
                        .toList();

        return new StudentPageResponse(
                students,
                results.getNumber(),
                results.getSize(),
                results.getTotalElements(),
                results.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public StudentRecord getStudent(Long studentId) {

        if (studentId == null || studentId < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid student ID"
            );
        }

        Student student = studentRepository
                .findById(studentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Student not found"
                ));

        return toStudentRecord(student);
    }

    // Convert database entities into safe API responses.

    private StudentRecord toStudentRecord(Student student) {

        return new StudentRecord(
                student.getId(),
                student.getRegistrationNumber(),
                student.getNameWithInitials(),
                student.getFullName(),
                student.getUniversityEmail(),
                student.getPhoneNumber(),
                student.getDegreeProgramme().getId(),
                student.getDegreeProgramme().getProgrammeCode(),
                student.getDegreeProgramme().getProgrammeName(),
                student.getIntakeAcademicYear(),
                student.isFourthYearDisplayEnabled()
        );
    }

    public record StudentRecord(
            Long id,
            String registrationNumber,
            String nameWithInitials,
            String fullName,
            String universityEmail,
            String phoneNumber,
            Long degreeProgrammeId,
            String degreeProgrammeCode,
            String degreeProgrammeName,
            String intakeAcademicYear,
            boolean fourthYearDisplayEnabled
    ) {
    }

    public record StudentPageResponse(
            List<StudentRecord> students,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
    }
}

