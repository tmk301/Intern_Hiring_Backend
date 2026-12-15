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
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "recruiter_studio_templates")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RecruiterStudioTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private User user;

    @Column(name = "template_name", nullable = false, length = 120)
    private String templateName;

    @Column(name = "job_type", length = 40)
    private String jobType;

    @Column(name = "work_mode", length = 40)
    private String workMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "blind_screening_mode", nullable = false, length = 32)
    private BlindScreeningMode blindScreeningMode = BlindScreeningMode.BLIND_CV_WITH_VIVA;

    @Column(name = "sla_days", nullable = false)
    private int slaDays = 5;

    @Column(name = "evaluation_focus_tags_json", columnDefinition = "TEXT")
    private String evaluationFocusTagsJson;

    @Column(name = "description_markdown", columnDefinition = "TEXT")
    private String descriptionMarkdown;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
