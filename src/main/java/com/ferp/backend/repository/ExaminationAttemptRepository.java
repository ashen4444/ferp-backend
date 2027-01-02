package com.ferp.backend.repository;

import com.ferp.backend.entity.ExaminationAttempt;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.time.Instant;
import com.ferp.backend.entity.User;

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

    @Modifying
    @Query("""
            UPDATE ExaminationAttempt a
            SET a.publicationStatus = :published,
                a.publishedBy = :staff, a.publishedAt = :publishedAt
            WHERE a.id = :attemptId
                AND a.publicationStatus = :unpublished
                AND a.publishedBy IS NULL AND a.publishedAt IS NULL
            """)
    int publishIfUnpublished(@Param("attemptId") Long attemptId,
            @Param("staff") User staff, @Param("publishedAt") Instant publishedAt,
            @Param("published") ExaminationAttempt.PublicationStatus published,
            @Param("unpublished") ExaminationAttempt.PublicationStatus unpublished);

    @EntityGraph(attributePaths = {"examinationSession", "studentModuleRegistration.module"})
    @Query("""
            SELECT a FROM ExaminationAttempt a
            WHERE a.studentModuleRegistration.annualRegistration.student.id = :studentId
                AND a.studentModuleRegistration.module.moduleId = :moduleId
            ORDER BY a.examinationSession.examinationAcademicYear ASC, a.attemptNumber ASC
            """)
    List<ExaminationAttempt> findPreviousForStudentAndModule(
            @Param("studentId") Long studentId, @Param("moduleId") Long moduleId);

    @EntityGraph(attributePaths = {"studentModuleRegistration.module", "examinationSession"})
    @Query("""
            SELECT a FROM ExaminationAttempt a
            WHERE a.studentModuleRegistration.annualRegistration.student.id = :studentId
            ORDER BY a.studentModuleRegistration.module.yearOfStudy,
                a.studentModuleRegistration.module.semester,
                a.studentModuleRegistration.module.moduleCode,
                a.attemptNumber, a.examinationSession.examinationAcademicYear
            """)
    List<ExaminationAttempt> findForStudentResults(@Param("studentId") Long studentId);
}
