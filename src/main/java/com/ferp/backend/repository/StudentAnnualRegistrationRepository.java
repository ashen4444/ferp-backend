package com.ferp.backend.repository;

import com.ferp.backend.entity.StudentAnnualRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentAnnualRegistrationRepository extends JpaRepository<StudentAnnualRegistration, Long> {
}
