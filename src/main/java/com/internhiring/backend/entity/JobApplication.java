package com.internhiring.backend.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "job_applications")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class JobApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "applicant_id", nullable = false)
    private User applicant;

    @Column(name = "applied_cv_url")
    private String appliedCvUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private JobApplicationStatus status = JobApplicationStatus.PENDING;

    @Column(name = "anonymous_code", length = 24)
    private String anonymousCode;

    @Column(name = "is_blind", nullable = false, columnDefinition = "boolean default false")
    private boolean blind = false;

    @Column(name = "unmasked_at")
    private LocalDateTime unmaskedAt;

    @Column(name = "sla_deadline_at")
    private LocalDateTime slaDeadlineAt;

    @Column(name = "sla_overdue_at")
    private LocalDateTime slaOverdueAt;

    @Column(name = "first_responded_at")
    private LocalDateTime firstRespondedAt;

    @Column(name = "sla_met")
    private Boolean slaMet;

    @Column(name = "sla_reminder_sent", nullable = false, columnDefinition = "boolean default false")
    private boolean slaReminderSent = false;

    @Column(name = "rejection_tags", columnDefinition = "TEXT")
    private String rejectionTags;

    @Column(name = "rejection_note", columnDefinition = "TEXT")
    private String rejectionNote;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "blind_cv_id")
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private CandidateBlindCv blindCv;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "authenticity_proof_id")
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private WorkAuthenticityProof authenticityProof;

    @Column(name = "recruiter_rubric_scores_json", columnDefinition = "TEXT")
    private String recruiterRubricScoresJson;

    @CreationTimestamp
    @Column(name = "applied_at", nullable = false, updatable = false)
    private LocalDateTime appliedAt;
}