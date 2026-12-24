package com.ferp.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "course_modules")
public class CourseModule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "module_id")
    private Long moduleId;

    @Column(name = "module_code", nullable = false, unique = true, length = 10)
    private String moduleCode;

    @Column(name = "module_name", nullable = false, length = 200)
    private String moduleName;

    @Column(name = "year_of_study", nullable = false)
    private Short yearOfStudy;

    @Column(name = "semester", nullable = false)
    private Short semester;

    @Column(name = "credit_value", nullable = false)
    private Short creditValue;

    @Column(name = "ever_assigned", nullable = false)
    private boolean everAssigned = false;

    @Column(name = "created_at", nullable = false, updatable = false)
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

    public Long getModuleId() {
        return moduleId;
    }

    public String getModuleCode() {
        return moduleCode;
    }

    public void setModuleCode(String moduleCode) {
        this.moduleCode = moduleCode;
    }

    public String getModuleName() {
        return moduleName;
    }

    public void setModuleName(String moduleName) {
        this.moduleName = moduleName;
    }

    public Short getYearOfStudy() {
        return yearOfStudy;
    }

    public void setYearOfStudy(Short yearOfStudy) {
        this.yearOfStudy = yearOfStudy;
    }

    public Short getSemester() {
        return semester;
    }

    public void setSemester(Short semester) {
        this.semester = semester;
    }

    public Short getCreditValue() {
        return creditValue;
    }

    public void setCreditValue(Short creditValue) {
        this.creditValue = creditValue;
    }

    public boolean isEverAssigned() {
        return everAssigned;
    }

    public void setEverAssigned(boolean everAssigned) {
        this.everAssigned = everAssigned;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
