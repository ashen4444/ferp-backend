package com.ferp.backend.repository;

import com.ferp.backend.entity.DegreeProgramme;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DegreeProgrammeRepository
        extends JpaRepository<DegreeProgramme, Long> {

    boolean existsByProgrammeCode(String programmeCode);

    boolean existsByRegistrationPrefix(String registrationPrefix);

    boolean existsByProgrammeCodeAndIdNot(
            String programmeCode, Long id);

    boolean existsByRegistrationPrefixAndIdNot(
            String registrationPrefix, Long id);

    List<DegreeProgramme>
    findByProgrammeCodeContainingIgnoreCaseOrProgrammeNameContainingIgnoreCase(
            String programmeCode, String programmeName);
}