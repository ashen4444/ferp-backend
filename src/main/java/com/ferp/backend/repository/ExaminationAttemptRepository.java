package com.ferp.backend.repository;

import com.ferp.backend.entity.ExaminationAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
