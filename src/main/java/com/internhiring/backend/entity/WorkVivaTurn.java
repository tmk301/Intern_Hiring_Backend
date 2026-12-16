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
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "work_viva_turns",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_work_viva_turns_proof_turn",
                columnNames = {"proof_id", "turn_number"}
        )
)
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WorkVivaTurn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "proof_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private WorkAuthenticityProof proof;

    @Column(name = "turn_number", nullable = false)
    private int turnNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "focus_dimension", nullable = false, length = 40)
    private VivaFocusDimension focusDimension;

    @Column(name = "question_text", nullable = false, columnDefinition = "TEXT")
    private String questionText;

    @Enumerated(EnumType.STRING)
    @Column(name = "question_source", nullable = false, length = 30)
    private VivaQuestionSource questionSource = VivaQuestionSource.STRUCTURAL_FALLBACK;

    @Column(name = "answer_text", columnDefinition = "TEXT")
    private String answerText;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt = LocalDateTime.now();

    @Column(name = "deadline_at", nullable = false)
    private LocalDateTime deadlineAt;

    @Column(name = "answered_at")
    private LocalDateTime answeredAt;

    @Column(name = "first_key_latency_ms")
    private Long firstKeyLatencyMs;

    @Column(name = "paste_chars", nullable = false, columnDefinition = "integer default 0")
    private int pasteChars = 0;

    @Column(name = "tab_switches", nullable = false, columnDefinition = "integer default 0")
    private int tabSwitches = 0;

    @Column(name = "fullscreen_exits", nullable = false, columnDefinition = "integer default 0")
    private int fullscreenExits = 0;

    @Column(name = "monotonic_typing_ratio")
    private Double monotonicTypingRatio;

    @Column(name = "turn_score")
    private Integer turnScore;

    @Column(name = "ai_observation", length = 500)
    private String aiObservation;

    @Column(name = "reference_path", length = 255)
    private String referencePath;

    @Column(name = "reference_excerpt", columnDefinition = "TEXT")
    private String referenceExcerpt;
}
