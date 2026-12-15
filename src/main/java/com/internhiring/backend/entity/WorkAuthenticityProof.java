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
@Table(name = "work_authenticity_proofs")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WorkAuthenticityProof {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "artifact_type", nullable = false, length = 30)
    private ArtifactType artifactType;

    @Column(name = "original_url", columnDefinition = "TEXT")
    private String originalUrl;

    @Column(name = "original_title", length = 255)
    private String originalTitle;

    @Column(name = "blind_title", nullable = false, length = 255)
    private String blindTitle;

    @Column(name = "tech_stack_json", columnDefinition = "TEXT")
    private String techStackJson;

    @Column(name = "anonymous_architecture_digest", columnDefinition = "TEXT")
    private String anonymousArchitectureDigest;

    @Column(name = "analyzed_context_internal", columnDefinition = "TEXT")
    private String analyzedContextInternal;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private VivaProofStatus status = VivaProofStatus.IN_VIVA;

    @Column(name = "current_turn", nullable = false, columnDefinition = "integer default 1")
    private int currentTurn = 1;

    @Column(name = "turn_deadline_at")
    private LocalDateTime turnDeadlineAt;

    @Column(name = "total_paste_events", nullable = false, columnDefinition = "integer default 0")
    private int totalPasteEvents = 0;

    @Column(name = "max_paste_chars", nullable = false, columnDefinition = "integer default 0")
    private int maxPasteChars = 0;

    @Column(name = "total_tab_switches", nullable = false, columnDefinition = "integer default 0")
    private int totalTabSwitches = 0;

    @Column(name = "fullscreen_exit_count", nullable = false, columnDefinition = "integer default 0")
    private int fullscreenExitCount = 0;

    @Column(name = "avg_first_key_latency_ms")
    private Long avgFirstKeyLatencyMs;

    @Column(name = "authenticity_score")
    private Integer authenticityScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "verdict", length = 30)
    private AuthenticationVerdict verdict;

    @Column(name = "score_breakdown_json", columnDefinition = "TEXT")
    private String scoreBreakdownJson;

    @Column(name = "authenticity_flags_json", columnDefinition = "TEXT")
    private String authenticityFlagsJson;

    @Column(name = "is_practice", nullable = false, columnDefinition = "boolean default false")
    private boolean practice = false;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt = LocalDateTime.now();

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
