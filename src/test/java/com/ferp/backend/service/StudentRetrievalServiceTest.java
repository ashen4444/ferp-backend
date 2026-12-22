
package com.ferp.backend.service;

import com.ferp.backend.entity.DegreeProgramme;
import com.ferp.backend.entity.Student;
import com.ferp.backend.repository.StudentRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudentRetrievalServiceTest {

    @Mock
    private StudentRepository studentRepository;

    @InjectMocks
    private StudentRetrievalService service;

    private Student sampleStudent() {

        DegreeProgramme programme = new DegreeProgramme();

        programme.setProgrammeCode("BS");
        programme.setProgrammeName("Biological Science");
        programme.setRegistrationPrefix("BS");
        programme.setDurationYears((short) 3);

        Student student = new Student();

        student.setRegistrationNumber("BS/2021/080");
        student.setNameWithInitials("A. B. Silva");
        student.setFullName("Amal Bandara Silva");
        student.setUniversityEmail("excel-bs080@stu.kln.ac.lk");
        student.setPhoneNumber("0773000080");
        student.setDegreeProgramme(programme);
        student.setIntakeAcademicYear("2021/2022");
        student.setFourthYearDisplayEnabled(false);

        return student;
    }

    @Test
    void shouldReturnPaginatedStudentRecords() {

        Page<Student> page = new PageImpl<>(
                List.of(sampleStudent()),
                PageRequest.of(0, 2),
                5
        );

        when(studentRepository.findAll(
                org.mockito.ArgumentMatchers
                        .<Specification<Student>>any(),
                any(Pageable.class)
        )).thenReturn(page);

        var result = service.getStudents(
                "Silva",
                2L,
                "2021/2022",
                0,
                2
        );

        assertEquals(1, result.students().size());
        assertEquals(0, result.page());
        assertEquals(2, result.size());
        assertEquals(5, result.totalElements());
        assertEquals(3, result.totalPages());

        assertEquals(
                "BS/2021/080",
                result.students().getFirst().registrationNumber()
        );

        assertEquals(
                "Biological Science",
                result.students().getFirst().degreeProgrammeName()
        );

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);

        verify(studentRepository).findAll(
                org.mockito.ArgumentMatchers
                        .<Specification<Student>>any(),
                pageableCaptor.capture()
        );

        assertEquals(
                2,
                pageableCaptor.getValue().getPageSize()
        );
    }

    @Test
    void shouldRetrieveIndividualStudent() {

        when(studentRepository.findById(3L))
                .thenReturn(Optional.of(sampleStudent()));

        var result = service.getStudent(3L);

        assertEquals(
                "BS/2021/080",
                result.registrationNumber()
        );

        assertEquals(
                "Amal Bandara Silva",
                result.fullName()
        );

        assertEquals(
                "BS",
                result.degreeProgrammeCode()
        );

        assertFalse(result.fourthYearDisplayEnabled());
    }

    @Test
    void shouldRejectNonexistentStudent() {

        when(studentRepository.findById(99L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getStudent(99L)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );
    }

    @Test
    void shouldRejectInvalidStudentId() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getStudent(0L)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(studentRepository);
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 20",
            "0, 0",
            "0, 101"
    })
    void shouldRejectInvalidPagination(
            int page,
            int size) {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getStudents(
                        null,
                        null,
                        null,
                        page,
                        size
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(studentRepository);
    }

    @Test
    void shouldRejectExcessivelyLongSearchText() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getStudents(
                        "A".repeat(101),
                        null,
                        null,
                        0,
                        20
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(studentRepository);
    }

    @Test
    void shouldRejectInvalidIntakeFormat() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getStudents(
                        null,
                        null,
                        "2021",
                        0,
                        20
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(studentRepository);
    }

    @Test
    void shouldRejectInvalidDegreeProgrammeId() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getStudents(
                        null,
                        -1L,
                        null,
                        0,
                        20
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(studentRepository);
    }
}

