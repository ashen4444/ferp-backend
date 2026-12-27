package com.ferp.backend.repository;

import com.ferp.backend.entity.StudentAnnualRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;

public interface StudentAnnualRegistrationRepository extends JpaRepository<StudentAnnualRegistration, Long> {
    boolean existsByStudent_IdAndAcademicYear(Long studentId, String academicYear);

    @Override
    @EntityGraph(attributePaths = "student")
    Optional<StudentAnnualRegistration> findById(Long id);

    @EntityGraph(attributePaths = "student")
    List<StudentAnnualRegistration> findByStudent_RegistrationNumberOrderByAcademicYearDesc(
            String registrationNumber);
}
