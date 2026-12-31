package com.ferp.backend.repository;

import com.ferp.backend.entity.ExaminationSession;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ExaminationSessionRepository extends JpaRepository<ExaminationSession, Long> {
    Optional<ExaminationSession> findByModule_ModuleIdAndExaminationAcademicYear(
            Long moduleId, String examinationAcademicYear);

    List<ExaminationSession> findByModule_ModuleIdOrderByExaminationAcademicYearDesc(Long moduleId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ExaminationSession s WHERE s.id = :id")
    Optional<ExaminationSession> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT s.module.moduleId FROM ExaminationSession s WHERE s.id = :id")
    Optional<Long> findModuleIdById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM ExaminationSession s
            WHERE s.module.moduleId = :moduleId AND s.examinationAcademicYear = :year
            """)
    Optional<ExaminationSession> findByModuleAndYearForUpdate(
            @Param("moduleId") Long moduleId, @Param("year") String year);
}
