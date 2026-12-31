package com.ferp.backend.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "examination_sessions")
public class ExaminationSession {

    public enum AttendanceStatus { NOT_COMPLETED, COMPLETED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_id", referencedColumnName = "module_id", nullable = false)
    private CourseModule module;

    @Column(name = "examination_academic_year", nullable = false, length = 9)
    private String examinationAcademicYear;

    @Column(nullable = false)
    private Short semester;

    @Enumerated(EnumType.STRING)
    @Column(name = "attendance_status", nullable = false, length = 20)
    private AttendanceStatus attendanceStatus = AttendanceStatus.NOT_COMPLETED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attendance_completed_by")
    private User attendanceCompletedBy;

    @Column(name = "attendance_completed_at")
    private Instant attendanceCompletedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public CourseModule getModule() { return module; }
    public void setModule(CourseModule module) { this.module = module; }
    public String getExaminationAcademicYear() { return examinationAcademicYear; }
    public void setExaminationAcademicYear(String examinationAcademicYear) { this.examinationAcademicYear = examinationAcademicYear; }
    public Short getSemester() { return semester; }
    public void setSemester(Short semester) { this.semester = semester; }
    public AttendanceStatus getAttendanceStatus() { return attendanceStatus; }
    public void setAttendanceStatus(AttendanceStatus attendanceStatus) { this.attendanceStatus = attendanceStatus; }
    public User getAttendanceCompletedBy() { return attendanceCompletedBy; }
    public void setAttendanceCompletedBy(User attendanceCompletedBy) { this.attendanceCompletedBy = attendanceCompletedBy; }
    public Instant getAttendanceCompletedAt() { return attendanceCompletedAt; }
    public void setAttendanceCompletedAt(Instant attendanceCompletedAt) { this.attendanceCompletedAt = attendanceCompletedAt; }
    public User getCreatedBy() { return createdBy; }
    public void setCreatedBy(User createdBy) { this.createdBy = createdBy; }
    public Instant getCreatedAt() { return createdAt; }
}
