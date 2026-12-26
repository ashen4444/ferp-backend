package com.ferp.backend.repository;

import com.ferp.backend.entity.CourseModule;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CourseModuleRepository extends JpaRepository<CourseModule, Long> {

    Optional<CourseModule> findByModuleCode(String moduleCode);

    boolean existsByModuleCode(String moduleCode);

    boolean existsByModuleCodeAndModuleIdNot(String moduleCode, Long moduleId);

    List<CourseModule> findAllByOrderByModuleCodeAsc();

    List<CourseModule> findByModuleCodeContainingIgnoreCaseOrModuleNameContainingIgnoreCaseOrderByModuleCodeAsc(
            String moduleCode, String moduleName);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM CourseModule m WHERE m.moduleId = :moduleId")
    Optional<CourseModule> findByIdForUpdate(@Param("moduleId") Long moduleId);
}
