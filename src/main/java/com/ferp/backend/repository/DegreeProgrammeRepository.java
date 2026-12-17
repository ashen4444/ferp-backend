package com.ferp.backend.repository;

import com.ferp.backend.entity.DegreeProgramme;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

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


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM DegreeProgramme p WHERE p.id = :id")
    Optional<DegreeProgramme> findByIdForUpdate(@Param("id") Long id);
}