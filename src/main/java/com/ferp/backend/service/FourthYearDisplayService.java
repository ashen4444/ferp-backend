package com.ferp.backend.service;

import com.ferp.backend.entity.Student;
import com.ferp.backend.repository.StudentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FourthYearDisplayService {

    private final StudentRepository studentRepository;

    public FourthYearDisplayService(StudentRepository studentRepository) {
        this.studentRepository = studentRepository;
    }

    @Transactional
    public FourthYearDisplayResult updateDisplay(Long studentId, Boolean enabled) {
        if (studentId == null || studentId < 1 || enabled == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid student ID and enabled value are required");
        }

        Student student = studentRepository.findByIdForUpdate(studentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found"));

        if (student.isFourthYearDisplayEnabled() != enabled) {
            student.setFourthYearDisplayEnabled(enabled);
            studentRepository.saveAndFlush(student);
        }

        return new FourthYearDisplayResult(
                student.getId(),
                student.getRegistrationNumber(),
                student.isFourthYearDisplayEnabled()
        );
    }

    public record FourthYearDisplayResult(
            Long id,
            String registrationNumber,
            boolean fourthYearDisplayEnabled
    ) {
    }
}
