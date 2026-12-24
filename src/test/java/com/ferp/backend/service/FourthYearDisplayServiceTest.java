package com.ferp.backend.service;

import com.ferp.backend.entity.Student;
import com.ferp.backend.repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FourthYearDisplayServiceTest {

    private final StudentRepository students = mock(StudentRepository.class);
    private final FourthYearDisplayService service = new FourthYearDisplayService(students);
    private Student student;

    @BeforeEach
    void setUp() {
        student = new Student();
        ReflectionTestUtils.setField(student, "id", 1L);
        student.setRegistrationNumber("BS/2021/084");
        student.setFullName("Amal Silva");
        student.setUniversityEmail("amal@stu.kln.ac.lk");
        student.setPhoneNumber("0773000084");
        student.setIntakeAcademicYear("2021/2022");
        when(students.findByIdForUpdate(1L)).thenReturn(Optional.of(student));
    }

    @Test
    void enablesAndPreservesOtherStudentInformation() {
        var result = service.updateDisplay(1L, true);

        assertEquals(1L, result.id());
        assertEquals("BS/2021/084", result.registrationNumber());
        assertTrue(result.fourthYearDisplayEnabled());
        assertEquals("Amal Silva", student.getFullName());
        assertEquals("amal@stu.kln.ac.lk", student.getUniversityEmail());
        assertEquals("0773000084", student.getPhoneNumber());
        assertEquals("2021/2022", student.getIntakeAcademicYear());
        verify(students).saveAndFlush(student);
    }

    @Test
    void disablesDisplay() {
        student.setFourthYearDisplayEnabled(true);

        var result = service.updateDisplay(1L, false);

        assertFalse(result.fourthYearDisplayEnabled());
        verify(students).saveAndFlush(student);
    }

    @Test
    void unchangedValueDoesNotWrite() {
        service.updateDisplay(1L, false);
        service.updateDisplay(1L, false);

        verify(students, never()).saveAndFlush(any());
    }

    @Test
    void nonexistentStudentReturnsNotFound() {
        var exception = assertThrows(ResponseStatusException.class,
                () -> service.updateDisplay(2L, true));
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    @Test
    void nullValueReturnsBadRequest() {
        var exception = assertThrows(ResponseStatusException.class,
                () -> service.updateDisplay(1L, null));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(students);
    }
}
