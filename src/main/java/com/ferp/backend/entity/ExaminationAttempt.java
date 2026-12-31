package com.ferp.backend.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "examination_attempts")
public class ExaminationAttempt {

    public enum AttemptType { INITIAL, ORDINARY_REPEAT, MEDICAL_FOLLOW_UP, WH_REPEAT }
    public enum AttendanceStatus { NOT_RECORDED, PRESENT, ABSENT }
    public enum MedicalStatus { NOT_APPLIED, PENDING, APPROVED, REJECTED }
    public enum WithheldStatus { NONE, UNDER_INVESTIGATION, CLEARED, PENALTY_CONFIRMED }
    public enum PublicationStatus { UNPUBLISHED, PUBLISHED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_module_registration_id", nullable = false)
    private StudentModuleRegistration studentModuleRegistration;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "examination_session_id", nullable = false)
    private ExaminationSession examinationSession;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "repeat_medical_registration_id")
    private RepeatMedicalRegistration repeatMedicalRegistration;

    @Column(name = "attempt_number", nullable = false)
    private Short attemptNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "attempt_type", nullable = false, length = 25)
    private AttemptType attemptType;

    @Enumerated(EnumType.STRING)
    @Column(name = "attendance_status", nullable = false, length = 20)
    private AttendanceStatus attendanceStatus = AttendanceStatus.NOT_RECORDED;

    @Enumerated(EnumType.STRING)
    @Column(name = "medical_status", nullable = false, length = 20)
    private MedicalStatus medicalStatus = MedicalStatus.NOT_APPLIED;

    @Enumerated(EnumType.STRING)
    @Column(name = "withheld_status", nullable = false, length = 30)
    private WithheldStatus withheldStatus = WithheldStatus.NONE;

    @Column(precision = 5, scale = 2)
    private BigDecimal marks;

    @Column(name = "calculated_grade", length = 3)
    private String calculatedGrade;

    @Column(name = "official_grade", length = 3)
    private String officialGrade;

    @Enumerated(EnumType.STRING)
    @Column(name = "publication_status", nullable = false, length = 20)
    private PublicationStatus publicationStatus = PublicationStatus.UNPUBLISHED;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by")
    private User updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "published_by")
    private User publishedBy;

    @Column(name = "published_at")
    private Instant publishedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() { updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public StudentModuleRegistration getStudentModuleRegistration() { return studentModuleRegistration; }
    public void setStudentModuleRegistration(StudentModuleRegistration studentModuleRegistration) { this.studentModuleRegistration = studentModuleRegistration; }
    public ExaminationSession getExaminationSession() { return examinationSession; }
    public void setExaminationSession(ExaminationSession examinationSession) { this.examinationSession = examinationSession; }
    public RepeatMedicalRegistration getRepeatMedicalRegistration() { return repeatMedicalRegistration; }
    public void setRepeatMedicalRegistration(RepeatMedicalRegistration repeatMedicalRegistration) { this.repeatMedicalRegistration = repeatMedicalRegistration; }
    public Short getAttemptNumber() { return attemptNumber; }
    public void setAttemptNumber(Short attemptNumber) { this.attemptNumber = attemptNumber; }
    public AttemptType getAttemptType() { return attemptType; }
    public void setAttemptType(AttemptType attemptType) { this.attemptType = attemptType; }
    public AttendanceStatus getAttendanceStatus() { return attendanceStatus; }
    public void setAttendanceStatus(AttendanceStatus attendanceStatus) { this.attendanceStatus = attendanceStatus; }
    public MedicalStatus getMedicalStatus() { return medicalStatus; }
    public void setMedicalStatus(MedicalStatus medicalStatus) { this.medicalStatus = medicalStatus; }
    public WithheldStatus getWithheldStatus() { return withheldStatus; }
    public void setWithheldStatus(WithheldStatus withheldStatus) { this.withheldStatus = withheldStatus; }
    public BigDecimal getMarks() { return marks; }
    public void setMarks(BigDecimal marks) { this.marks = marks; }
    public String getCalculatedGrade() { return calculatedGrade; }
    public void setCalculatedGrade(String calculatedGrade) { this.calculatedGrade = calculatedGrade; }
    public String getOfficialGrade() { return officialGrade; }
    public void setOfficialGrade(String officialGrade) { this.officialGrade = officialGrade; }
    public PublicationStatus getPublicationStatus() { return publicationStatus; }
    public void setPublicationStatus(PublicationStatus publicationStatus) { this.publicationStatus = publicationStatus; }
    public User getCreatedBy() { return createdBy; }
    public void setCreatedBy(User createdBy) { this.createdBy = createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public User getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(User updatedBy) { this.updatedBy = updatedBy; }
    public Instant getUpdatedAt() { return updatedAt; }
    public User getPublishedBy() { return publishedBy; }
    public void setPublishedBy(User publishedBy) { this.publishedBy = publishedBy; }
    public Instant getPublishedAt() { return publishedAt; }
    public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
    public void touch() { updatedAt = Instant.now(); }
}
