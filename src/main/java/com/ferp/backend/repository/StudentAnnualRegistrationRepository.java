package com.ferp.backend.repository;

import com.ferp.backend.entity.StudentAnnualRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface StudentAnnualRegistrationRepository extends JpaRepository<StudentAnnualRegistration, Long> {
    boolean existsByStudent_IdAndAcademicYear(Long studentId, String academicYear);

    @Override
    @EntityGraph(attributePaths = "student")
    Optional<StudentAnnualRegistration> findById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "student")
    @Query("SELECT r FROM StudentAnnualRegistration r WHERE r.id = :id")
    Optional<StudentAnnualRegistration> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = "student")
    List<StudentAnnualRegistration> findByStudent_RegistrationNumberOrderByAcademicYearDesc(
            String registrationNumber);
}
