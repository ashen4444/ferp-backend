
package com.ferp.backend.repository;

import com.ferp.backend.entity.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StudentRepository
        extends JpaRepository<Student, Long> {

    boolean existsByRegistrationNumber(
            String registrationNumber);

    boolean existsByUniversityEmailIgnoreCase(
            String universityEmail);

    boolean existsByPhoneNumber(
            String phoneNumber);

    boolean existsByDegreeProgramme_Id(
            Long degreeProgrammeId);

    Optional<Student> findByRegistrationNumber(
            String registrationNumber);

    List<Student>
    findByDegreeProgramme_IdAndIntakeAcademicYearOrderByRegistrationNumberAsc(
            Long degreeProgrammeId,
            String intakeAcademicYear
    );
}

