package com.ferp.backend.repository;

import com.ferp.backend.entity.CourseModule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CourseModuleRepository extends JpaRepository<CourseModule, Long> {

    Optional<CourseModule> findByModuleCode(String moduleCode);

    boolean existsByModuleCode(String moduleCode);
}
