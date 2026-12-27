package com.ferp.backend.repository;

import com.ferp.backend.entity.StudentModuleRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentModuleRegistrationRepository extends JpaRepository<StudentModuleRegistration, Long> {
}
