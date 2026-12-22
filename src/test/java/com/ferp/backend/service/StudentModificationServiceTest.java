package com.ferp.backend.service;

import com.ferp.backend.dto.StudentImportRow;
import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.entity.Student;
import com.ferp.backend.repository.DegreeProgrammeRepository;
import com.ferp.backend.repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class StudentModificationServiceTest {

    private final StudentRepository students = mock(StudentRepository.class);
    private final DegreeProgrammeRepository programmes = mock(DegreeProgrammeRepository.class);
    private final StudentModificationService service =
            new StudentModificationService(students, programmes, new StudentDataValidator());

    private Student student;

    @BeforeEach
    void setUp() {
        student = new Student();
        ReflectionTestUtils.setField(student, "id", 1L);
        student.setRegistrationNumber("BS/2021/084");
        student.setNameWithInitials("A. B. Silva");
        student.setFullName("Amal Bandara Silva");
        student.setUniversityEmail("amal@stu.kln.ac.lk");
        student.setPhoneNumber("0773000084");
        student.setIntakeAcademicYear("2021/2022");
        student.setFourthYearDisplayEnabled(true);
        when(students.findByIdForUpdate(1L)).thenReturn(Optional.of(student));

        DegreeProgramme programme = new DegreeProgramme();
        ReflectionTestUtils.setField(programme, "id", 2L);
        programme.setRegistrationPrefix("BS");
        when(programmes.findByIdForUpdate(2L)).thenReturn(Optional.of(programme));
    }

    private StudentImportRow row(String registration, String email, String phone) {
        return new StudentImportRow(registration, "A. Silva", "Amal Silva", email, phone);
    }

    private StudentImportRow changed() {
        return row("BS/2021/085", "NEW@stu.kln.ac.lk", "0773000085");
    }

    private ResponseStatusException failure(Long id, StudentImportRow row, Long programmeId) {
        return assertThrows(ResponseStatusException.class,
                () -> service.updateStudent(id, row, programmeId, "2021/2022"));
    }

    @Test
    void updatesAllEditableFieldsAndPreservesDisplaySetting() {
        var result = service.updateStudent(1L, changed(), 2L, "2021/2022");
        assertEquals(1L, result.id());
        assertEquals("BS/2021/085", result.registrationNumber());
        assertEquals("A. Silva", result.nameWithInitials());
        assertEquals("Amal Silva", result.fullName());
        assertEquals("new@stu.kln.ac.lk", result.universityEmail());
        assertEquals("0773000085", result.phoneNumber());
        assertEquals(2L, result.degreeProgrammeId());
        assertEquals("2021/2022", result.intakeAcademicYear());
        assertTrue(result.fourthYearDisplayEnabled());
        verify(students).saveAndFlush(student);
    }

    @Test
    void updatesNamesWithoutTreatingOwnIdentifiersAsDuplicates() {
        var result = service.updateStudent(1L,
                row("BS/2021/084", "AMAL@stu.kln.ac.lk", "0773000084"),
                2L, "2021/2022");
        assertEquals("Amal Silva", result.fullName());
        assertEquals("amal@stu.kln.ac.lk", result.universityEmail());
        verify(students, never()).existsByRegistrationNumber(any());
        verify(students, never()).existsByUniversityEmailIgnoreCase(any());
        verify(students, never()).existsByPhoneNumber(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"registration", "email", "phone"})
    void rejectsDuplicateIdentifiers(String field) {
        switch (field) {
            case "registration" -> when(students.existsByRegistrationNumber("BS/2021/085"))
                    .thenReturn(true);
            case "email" -> when(students.existsByUniversityEmailIgnoreCase("new@stu.kln.ac.lk"))
                    .thenReturn(true);
            case "phone" -> when(students.existsByPhoneNumber("0773000085"))
                    .thenReturn(true);
        }
        assertEquals(HttpStatus.CONFLICT, failure(1L, changed(), 2L).getStatusCode());
        verify(students, never()).saveAndFlush(any());
    }

    @Test
    void rejectsInvalidDataBeforeMutation() {
        var invalid = row("ZZ/2020/001", "bad@example.com", "123");
        assertEquals(HttpStatus.BAD_REQUEST, failure(1L, invalid, 2L).getStatusCode());
        assertEquals("BS/2021/084", student.getRegistrationNumber());
        verify(students, never()).saveAndFlush(any());
    }

    @Test
    void rejectsMissingStudent() {
        when(students.findByIdForUpdate(3L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, failure(3L, changed(), 2L).getStatusCode());
    }

    @Test
    void rejectsMissingProgramme() {
        when(programmes.findByIdForUpdate(4L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, failure(1L, changed(), 4L).getStatusCode());
        verify(students, never()).saveAndFlush(any());
    }

    @Test
    void rejectsInvalidIdsAndMissingRow() {
        assertEquals(HttpStatus.BAD_REQUEST, failure(0L, changed(), 2L).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, failure(1L, changed(), 0L).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, failure(1L, null, 2L).getStatusCode());
        verify(students, never()).saveAndFlush(any());
    }

    @Test
    void mapsDatabaseConflictWithoutExposingDetails() {
        when(students.saveAndFlush(student))
                .thenThrow(new DataIntegrityViolationException("private database detail"));
        var error = failure(1L, changed(), 2L);
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertFalse(error.getReason().contains("private database detail"));
    }
}
