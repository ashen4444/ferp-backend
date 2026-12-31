package com.ferp.backend.repository;

import com.ferp.backend.entity.ExaminationSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExaminationSessionRepository extends JpaRepository<ExaminationSession, Long> {
    Optional<ExaminationSession> findByModule_ModuleIdAndExaminationAcademicYear(
            Long moduleId, String examinationAcademicYear);

    List<ExaminationSession> findByModule_ModuleIdOrderByExaminationAcademicYearDesc(Long moduleId);
}
