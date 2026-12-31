package com.ferp.backend.repository;

import com.ferp.backend.entity.RepeatMedicalRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RepeatMedicalRegistrationRepository extends JpaRepository<RepeatMedicalRegistration, Long> {
    Optional<RepeatMedicalRegistration> findByExaminationSession_IdAndStudentModuleRegistration_Id(
            Long examinationSessionId, Long studentModuleRegistrationId);

    List<RepeatMedicalRegistration> findByStudentModuleRegistration_IdOrderByIdAsc(
            Long studentModuleRegistrationId);
}
