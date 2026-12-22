
package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.repository.DegreeProgrammeRepository;
import com.ferp.backend.repository.StudentRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class StudentCsvImportRollbackIntegrationTest {

    @Autowired
    private StudentImportService importService;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private DegreeProgrammeRepository programmeRepository;

    @Autowired
    private DataSource dataSource;

    @MockitoBean
    private StudentFileValidationService validationService;

    private static final String INTAKE = "2021/2022";

    private Long createdProgrammeId;

    @Test
    void shouldRollbackEntireBatchWhenDatabaseRejectsSecondStudent()
            throws Exception {

        // Safety check: never run against the main database.

        try (Connection connection = dataSource.getConnection()) {

            assertEquals(
                    "ferp_test",
                    connection.getCatalog(),
                    "This test must only run against ferp_test"
            );
        }

        // Create a temporary degree programme.

        DegreeProgramme programme = new DegreeProgramme();

        programme.setProgrammeCode("ZZ");
        programme.setProgrammeName("Rollback Test Programme");
        programme.setRegistrationPrefix("ZZ");
        programme.setDurationYears((short) 3);

        programme = programmeRepository.saveAndFlush(programme);

        createdProgrammeId = programme.getId();

        long countBefore = studentRepository.count();

        // Two students have different registration numbers
        // but the same university email.

        StudentImportRow firstStudent = new StudentImportRow(
                "ZZ/2021/001",
                "A. B. Fernando",
                "Amal Bandara Fernando",
                "rollback-test@stu.kln.ac.lk",
                "0771234567"
        );

        StudentImportRow secondStudent = new StudentImportRow(
                "ZZ/2021/002",
                "C. D. Perera",
                "Chamara Dilshan Perera",
                "rollback-test@stu.kln.ac.lk",
                "0712345678"
        );

        // Simulate successful file validation.
        // We deliberately allow duplicate emails in the mock
        // to test PostgreSQL's uniqueness constraint.

        var preview =
                new StudentImportValidationService.StudentImportPreview(
                        List.of(
                                new StudentImportValidationService.StudentPreviewRow(
                                        1,
                                        firstStudent,
                                        List.of()
                                ),
                                new StudentImportValidationService.StudentPreviewRow(
                                        2,
                                        secondStudent,
                                        List.of()
                                )
                        ),
                        List.of(),
                        true
                );

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "students.csv",
                "text/csv",
                new byte[]{1}
        );

        // Mock the shared file validation service.

        when(validationService.validateFile(
                file,
                createdProgrammeId,
                INTAKE
        )).thenReturn(preview);

        // PostgreSQL should reject the second student's
        // duplicate university email.

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> importService.confirmImport(
                        file,
                        createdProgrammeId,
                        INTAKE
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        // Verify that the entire transaction was rolled back.

        assertEquals(
                countBefore,
                studentRepository.count()
        );

        assertFalse(
                studentRepository.existsByRegistrationNumber(
                        "ZZ/2021/001"
                )
        );

        assertFalse(
                studentRepository.existsByRegistrationNumber(
                        "ZZ/2021/002"
                )
        );

        // Confirm that the shared validation service was called.

        verify(validationService).validateFile(
                file,
                createdProgrammeId,
                INTAKE
        );
    }

    @AfterEach
    void cleanUp() throws SQLException {

        if (createdProgrammeId == null) {
            return;
        }

        // Safety check before deleting any test records.

        try (Connection connection = dataSource.getConnection()) {

            assertEquals(
                    "ferp_test",
                    connection.getCatalog(),
                    "Cleanup must only run against ferp_test"
            );
        }

        // Remove test students if an insertion problem occurred.

        studentRepository.deleteAll(
                studentRepository
                        .findByDegreeProgramme_IdAndIntakeAcademicYearOrderByRegistrationNumberAsc(
                                createdProgrammeId,
                                INTAKE
                        )
        );

        // Remove the temporary degree programme.

        programmeRepository.deleteById(createdProgrammeId);
    }
}
