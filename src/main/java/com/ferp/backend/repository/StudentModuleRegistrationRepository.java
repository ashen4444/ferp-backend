package com.ferp.backend.repository;

import com.ferp.backend.entity.StudentModuleRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;

public interface StudentModuleRegistrationRepository extends JpaRepository<StudentModuleRegistration, Long> {
    @EntityGraph(attributePaths = "module")
    List<StudentModuleRegistration> findByAnnualRegistration_IdOrderByIdAsc(Long annualRegistrationId);
}
