package com.ferp.backend.repository;

import com.ferp.backend.entity.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.EntityGraph;

public interface StudentRepository
        extends JpaRepository<Student, Long>,
                JpaSpecificationExecutor<Student>{

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Student s WHERE s.id = :id")
    Optional<Student> findByIdForUpdate(@Param("id") Long id);

    boolean existsByRegistrationNumber(
            String registrationNumber);

    boolean existsByUniversityEmailIgnoreCase(
            String universityEmail);

    boolean existsByPhoneNumber(
            String phoneNumber);

    boolean existsByDegreeProgramme_Id(
            Long degreeProgrammeId);

    Optional<Student> findByRegistrationNumber(
            String registrationNumber);

    @EntityGraph(attributePaths = "degreeProgramme")
    Optional<Student> findByUserAccount_Id(Long userAccountId);

    List<Student>
    findByDegreeProgramme_IdAndIntakeAcademicYearOrderByRegistrationNumberAsc(
            Long degreeProgrammeId,
            String intakeAcademicYear
    );


    @Query("""
       SELECT s.registrationNumber
       FROM Student s
       WHERE s.registrationNumber IN :numbers
       """)
    List<String> findExistingRegistrationNumbers(
            @Param("numbers") Collection<String> numbers);


    @Query("""
       SELECT LOWER(s.universityEmail)
       FROM Student s
       WHERE LOWER(s.universityEmail) IN :emails
       """)
    List<String> findExistingUniversityEmails(
            @Param("emails") Collection<String> emails);


    @Query("""
       SELECT s.phoneNumber
       FROM Student s
       WHERE s.phoneNumber IN :numbers
       """)
    List<String> findExistingPhoneNumbers(
            @Param("numbers") Collection<String> numbers);

}

