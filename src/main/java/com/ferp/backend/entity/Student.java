
package com.ferp.backend.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "students")
public class Student {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "registration_number",
            nullable = false, unique = true, length = 11)
    private String registrationNumber;

    @Column(name = "name_with_initials",
            nullable = false, length = 150)
    private String nameWithInitials;

    @Column(name = "full_name",
            nullable = false, length = 200)
    private String fullName;

    @Column(name = "university_email",
            nullable = false, unique = true, length = 254)
    private String universityEmail;

    @Column(name = "phone_number",
            nullable = false, unique = true, length = 10)
    private String phoneNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "degree_programme_id", nullable = false)
    private DegreeProgramme degreeProgramme;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_account_id", unique = true)
    private User userAccount;

    @Column(name = "intake_academic_year",
            nullable = false, length = 9)
    private String intakeAcademicYear;

    @Column(name = "fourth_year_display_enabled",
            nullable = false)
    private boolean fourthYearDisplayEnabled = false;

    @Column(name = "created_at",
            nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getRegistrationNumber() {
        return registrationNumber;
    }

    public void setRegistrationNumber(String registrationNumber) {
        this.registrationNumber = registrationNumber;
    }

    public String getNameWithInitials() {
        return nameWithInitials;
    }

    public void setNameWithInitials(String nameWithInitials) {
        this.nameWithInitials = nameWithInitials;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getUniversityEmail() {
        return universityEmail;
    }

    public void setUniversityEmail(String universityEmail) {
        this.universityEmail = universityEmail;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public DegreeProgramme getDegreeProgramme() {
        return degreeProgramme;
    }

    public User getUserAccount() { return userAccount; }

    public void setUserAccount(User userAccount) { this.userAccount = userAccount; }

    public void setDegreeProgramme(DegreeProgramme degreeProgramme) {
        this.degreeProgramme = degreeProgramme;
    }

    public String getIntakeAcademicYear() {
        return intakeAcademicYear;
    }

    public void setIntakeAcademicYear(String intakeAcademicYear) {
        this.intakeAcademicYear = intakeAcademicYear;
    }

    public boolean isFourthYearDisplayEnabled() {
        return fourthYearDisplayEnabled;
    }

    public void setFourthYearDisplayEnabled(
            boolean fourthYearDisplayEnabled) {
        this.fourthYearDisplayEnabled = fourthYearDisplayEnabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

