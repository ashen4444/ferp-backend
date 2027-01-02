package com.ferp.backend.repository;

import com.ferp.backend.entity.StudentModuleRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface StudentModuleRegistrationRepository extends JpaRepository<StudentModuleRegistration, Long> {
    @EntityGraph(attributePaths = "module")
    List<StudentModuleRegistration> findByAnnualRegistration_IdOrderByIdAsc(Long annualRegistrationId);

    @EntityGraph(attributePaths = "module")
    @Query("""
            SELECT r FROM StudentModuleRegistration r
            WHERE r.annualRegistration.student.id = :studentId
                AND r.registrationStatus = :status
            ORDER BY r.module.yearOfStudy, r.module.semester, r.module.moduleCode, r.id
            """)
    List<StudentModuleRegistration> findParticipatingForStudent(
            @Param("studentId") Long studentId,
            @Param("status") StudentModuleRegistration.RegistrationStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM StudentModuleRegistration r " +
            "WHERE r.id = :registrationId AND r.annualRegistration.id = :annualId")
    Optional<StudentModuleRegistration> findByIdAndAnnualIdForUpdate(
            @Param("registrationId") Long registrationId,
            @Param("annualId") Long annualId);

    boolean existsByAnnualRegistration_IdAndModule_ModuleIdAndIdNot(
            Long annualId, Long moduleId, Long registrationId);

    @EntityGraph(attributePaths = {"annualRegistration", "module"})
    List<StudentModuleRegistration> findByAnnualRegistration_Student_IdAndModule_ModuleIdAndRegistrationStatus(
            Long studentId, Long moduleId, StudentModuleRegistration.RegistrationStatus status);

    @EntityGraph(attributePaths = {"annualRegistration.student", "module"})
    List<StudentModuleRegistration> findByModule_ModuleIdAndAnnualRegistration_AcademicYearAndRegistrationStatus(
            Long moduleId, String academicYear, StudentModuleRegistration.RegistrationStatus status);
}
