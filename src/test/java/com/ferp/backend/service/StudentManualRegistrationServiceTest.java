package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.entity.Student;
import com.ferp.backend.repository.DegreeProgrammeRepository;
import com.ferp.backend.repository.StudentRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentManualRegistrationServiceTest {

    @Mock
    private StudentDataValidator dataValidator;

    @Mock
    private DegreeProgrammeRepository programmeRepository;

    @Mock
    private StudentRepository studentRepository;

    @InjectMocks
    private StudentManualRegistrationService service;

    private static final Long PROGRAMME_ID = 2L;
    private static final String INTAKE = "2021/2022";

    private StudentImportRow validStudent() {
        return new StudentImportRow(
                "BS/2021/084",
                "A. B. Silva",
                "Amal Bandara Silva",
                "manual-bs084@stu.kln.ac.lk",
                "0773000084"
        );
    }

    private DegreeProgramme programme() {
        DegreeProgramme programme = new DegreeProgramme();
        programme.setProgrammeCode("BS");
        programme.setProgrammeName("Biological Science");
        programme.setRegistrationPrefix("BS");
        programme.setDurationYears((short) 3);
        return programme;
    }

    private void mockProgramme() {
        when(programmeRepository.findByIdForUpdate(PROGRAMME_ID))
                .thenReturn(Optional.of(programme()));
    }

    @Test
    void shouldRegisterValidStudent() {

        mockProgramme();

        when(studentRepository.saveAndFlush(any(Student.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.registerStudent(
                validStudent(), PROGRAMME_ID, INTAKE
        );

        assertEquals("BS/2021/084", result.registrationNumber());
        assertEquals("Amal Bandara Silva", result.fullName());
        assertEquals(INTAKE, result.intakeAcademicYear());

        verify(studentRepository)
                .saveAndFlush(any(Student.class));
    }

    @Test
    void shouldRejectInvalidStudentData() {

        mockProgramme();

        when(dataValidator.validate(
                any(), any(), eq(INTAKE)
        )).thenReturn(List.of("Invalid phone number"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.registerStudent(
                        validStudent(), PROGRAMME_ID, INTAKE
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(studentRepository, never())
                .saveAndFlush(any(Student.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"REGISTRATION", "EMAIL", "PHONE"})
    void shouldRejectDuplicateStudentInformation(String field) {

        mockProgramme();

        switch (field) {
            case "REGISTRATION" ->
                    when(studentRepository.existsByRegistrationNumber(
                            "BS/2021/084"
                    )).thenReturn(true);

            case "EMAIL" ->
                    when(studentRepository.existsByUniversityEmailIgnoreCase(
                            "manual-bs084@stu.kln.ac.lk"
                    )).thenReturn(true);

            case "PHONE" ->
                    when(studentRepository.existsByPhoneNumber(
                            "0773000084"
                    )).thenReturn(true);
        }

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.registerStudent(
                        validStudent(), PROGRAMME_ID, INTAKE
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(studentRepository, never())
                .saveAndFlush(any(Student.class));
    }

    @Test
    void shouldRejectNonexistentDegreeProgramme() {

        when(programmeRepository.findByIdForUpdate(PROGRAMME_ID))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.registerStudent(
                        validStudent(), PROGRAMME_ID, INTAKE
                )
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verifyNoInteractions(studentRepository);
    }

    @Test
    void shouldRejectMissingProgrammeId() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.registerStudent(
                        validStudent(), null, INTAKE
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                programmeRepository,
                studentRepository
        );
    }

    @Test
    void shouldHandleDatabaseConflict() {

        mockProgramme();

        when(studentRepository.saveAndFlush(any(Student.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "Duplicate student"
                ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.registerStudent(
                        validStudent(), PROGRAMME_ID, INTAKE
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }
}

