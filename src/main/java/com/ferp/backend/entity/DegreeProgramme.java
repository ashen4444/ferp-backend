package com.ferp.backend.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "degree_programmes")
public class DegreeProgramme {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "programme_code", nullable = false,
            unique = true, length = 4)
    private String programmeCode;

    @Column(name = "programme_name", nullable = false,
            length = 100)
    private String programmeName;

    @Column(name = "duration_years", nullable = false)
    private Short durationYears;

    @Column(name = "registration_prefix", nullable = false,
            unique = true, length = 2)
    private String registrationPrefix;

    @Column(name = "created_at", nullable = false,
            updatable = false)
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

    public String getProgrammeCode() {
        return programmeCode;
    }

    public void setProgrammeCode(String programmeCode) {
        this.programmeCode = programmeCode;
    }

    public String getProgrammeName() {
        return programmeName;
    }

    public void setProgrammeName(String programmeName) {
        this.programmeName = programmeName;
    }

    public Short getDurationYears() {
        return durationYears;
    }

    public void setDurationYears(Short durationYears) {
        this.durationYears = durationYears;
    }

    public String getRegistrationPrefix() {
        return registrationPrefix;
    }

    public void setRegistrationPrefix(String registrationPrefix) {
        this.registrationPrefix = registrationPrefix;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
