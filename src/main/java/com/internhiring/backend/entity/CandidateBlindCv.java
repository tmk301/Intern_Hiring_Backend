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
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "candidate_blind_cvs")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CandidateBlindCv {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private User user;

    @Column(name = "source_cv_id", length = 100)
    private String sourceCvId;

    @Column(name = "source_cv_url", columnDefinition = "TEXT")
    private String sourceCvUrl;

    @Column(name = "source_file_name", length = 255)
    private String sourceFileName;

    @Column(name = "headline_role", length = 200)
    private String headlineRole;

    @Column(name = "summary_blind", columnDefinition = "TEXT")
    private String summaryBlind;

    @Column(name = "skills_json", columnDefinition = "TEXT")
    private String skillsJson;

    @Column(name = "projects_json", columnDefinition = "TEXT")
    private String projectsJson;

    @Column(name = "experience_json", columnDefinition = "TEXT")
    private String experienceJson;

    @Column(name = "achievements_json", columnDefinition = "TEXT")
    private String achievementsJson;

    @Column(name = "spoken_languages_json", columnDefinition = "TEXT")
    private String spokenLanguagesJson;

    @Column(name = "redacted_items_json", columnDefinition = "TEXT")
    private String redactedItemsJson;

    @Column(name = "redacted_count", nullable = false, columnDefinition = "integer default 0")
    private int redactedCount = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "extraction_source", nullable = false, length = 30)
    private BlindCvExtractionSource extractionSource = BlindCvExtractionSource.DETERMINISTIC_PARSER;

    @Column(name = "is_active", nullable = false, columnDefinition = "boolean default true")
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
