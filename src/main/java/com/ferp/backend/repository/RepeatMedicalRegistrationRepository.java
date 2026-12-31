package com.ferp.backend.repository;

import com.ferp.backend.entity.RepeatMedicalRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RepeatMedicalRegistrationRepository extends JpaRepository<RepeatMedicalRegistration, Long> {
    Optional<RepeatMedicalRegistration> findByExaminationSession_IdAndStudentModuleRegistration_Id(
            Long examinationSessionId, Long studentModuleRegistrationId);

    List<RepeatMedicalRegistration> findByStudentModuleRegistration_IdOrderByIdAsc(
            Long studentModuleRegistrationId);

    @EntityGraph(attributePaths = {"studentModuleRegistration.module",
            "studentModuleRegistration.annualRegistration.student", "examinationSession", "createdBy"})
    @Query("""
            SELECT r FROM RepeatMedicalRegistration r
            WHERE r.studentModuleRegistration.annualRegistration.student.id = :studentId
            ORDER BY r.examinationSession.examinationAcademicYear DESC, r.id ASC
            """)
    List<RepeatMedicalRegistration> findForStudent(@Param("studentId") Long studentId);

    @EntityGraph(attributePaths = {"studentModuleRegistration.annualRegistration.student",
            "studentModuleRegistration.module", "examinationSession"})
    List<RepeatMedicalRegistration> findByExaminationSession_IdAndRegistrationStatus(
            Long sessionId, RepeatMedicalRegistration.RegistrationStatus status);
}
