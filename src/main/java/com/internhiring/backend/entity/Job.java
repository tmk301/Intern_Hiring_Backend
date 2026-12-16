package com.internhiring.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "jobs")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "company")
    private String company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recruiter_id")
    private User recruiter;

    @Column(name = "employer_name")
    private String employerName;

    @Column(name = "employer_email")
    private String employerEmail;

    @Column(name = "location")
    private String location;

    @Column(name = "type")
    private String type;

    @Column(name = "salary")
    private String salary;

    @Column(name = "experience")
    private String experience;

    @Column(name = "currency")
    private String currency;

    @Column(name = "mode")
    private String mode;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    @Column(name = "application_deadline")
    private LocalDate applicationDeadline;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private JobStatus status = JobStatus.PENDING;

    @Column(name = "hidden", nullable = false, columnDefinition = "boolean default false")
    private boolean hidden = false;

    /** Set when a moderator hides the job; recruiters may not unhide such jobs. */
    @Column(name = "hidden_by_moderator", nullable = false, columnDefinition = "boolean default false")
    private boolean hiddenByModerator = false;

    @Column(name = "view_count", nullable = false, columnDefinition = "bigint default 0")
    private long viewCount = 0;

    @Column(name = "favorite_count", nullable = false, columnDefinition = "bigint default 0")
    private long favoriteCount = 0;

    @Column(name = "sla_days", nullable = false, columnDefinition = "integer default 7")
    private int slaDays = 7;

    @Column(name = "blind_mode_enabled", nullable = false, columnDefinition = "boolean default false")
    private boolean blindModeEnabled = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "blind_screening_mode", nullable = false, length = 32)
    private BlindScreeningMode blindScreeningMode = BlindScreeningMode.STANDARD_CV;

    @Column(name = "evaluation_focus_tags", columnDefinition = "TEXT")
    private String evaluationFocusTags;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public BlindScreeningMode resolveEffectiveBlindScreeningMode() {
        if (blindScreeningMode != null && blindScreeningMode != BlindScreeningMode.STANDARD_CV) {
            return blindScreeningMode;
        }
        return blindModeEnabled ? BlindScreeningMode.MICRO_TASK : BlindScreeningMode.STANDARD_CV;
    }
}
