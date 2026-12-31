package com.ferp.backend.repository;

import com.ferp.backend.entity.ExaminationAttempt;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ExaminationAttemptRepository extends JpaRepository<ExaminationAttempt, Long> {
    List<ExaminationAttempt> findByStudentModuleRegistration_IdOrderByAttemptNumberAsc(
            Long studentModuleRegistrationId);

    Optional<ExaminationAttempt> findByStudentModuleRegistration_IdAndAttemptNumber(
            Long studentModuleRegistrationId, Short attemptNumber);

    Optional<ExaminationAttempt> findByExaminationSession_IdAndStudentModuleRegistration_Id(
            Long examinationSessionId, Long studentModuleRegistrationId);

    Optional<ExaminationAttempt> findByRepeatMedicalRegistration_Id(Long repeatMedicalRegistrationId);

    List<ExaminationAttempt> findByExaminationSession_IdOrderByIdAsc(Long examinationSessionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a FROM ExaminationAttempt a
            WHERE a.examinationSession.id = :sessionId ORDER BY a.id ASC
            """)
    List<ExaminationAttempt> findBySessionForUpdate(@Param("sessionId") Long sessionId);

    @EntityGraph(attributePaths = {"examinationSession", "studentModuleRegistration.module"})
    @Query("""
            SELECT a FROM ExaminationAttempt a
            WHERE a.studentModuleRegistration.annualRegistration.student.id = :studentId
                AND a.studentModuleRegistration.module.moduleId = :moduleId
            ORDER BY a.examinationSession.examinationAcademicYear ASC, a.attemptNumber ASC
            """)
    List<ExaminationAttempt> findPreviousForStudentAndModule(
            @Param("studentId") Long studentId, @Param("moduleId") Long moduleId);
}
