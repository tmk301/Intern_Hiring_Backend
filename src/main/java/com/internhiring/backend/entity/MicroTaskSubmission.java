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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "micro_task_submissions")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MicroTaskSubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false, unique = true)
    private JobApplication application;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "deadline_at", nullable = false)
    private LocalDateTime deadlineAt;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    @Column(name = "total_paste_events", nullable = false, columnDefinition = "integer default 0")
    private int totalPasteEvents = 0;

    @Column(name = "max_paste_chars", nullable = false, columnDefinition = "integer default 0")
    private int maxPasteChars = 0;

    @Column(name = "total_tab_switches", nullable = false, columnDefinition = "integer default 0")
    private int totalTabSwitches = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "authenticity_level", length = 20)
    private AuthenticityLevel authenticityLevel;

    @Column(name = "authenticity_flags", columnDefinition = "TEXT")
    private String authenticityFlags;

    @Column(name = "defense_question", columnDefinition = "TEXT")
    private String defenseQuestion;

    @Enumerated(EnumType.STRING)
    @Column(name = "defense_source", length = 30)
    private DefenseSource defenseSource;

    @Column(name = "defense_started_at")
    private LocalDateTime defenseStartedAt;

    @Column(name = "defense_deadline_at")
    private LocalDateTime defenseDeadlineAt;

    @Column(name = "defense_submitted_at")
    private LocalDateTime defenseSubmittedAt;

    @Column(name = "defense_answer", columnDefinition = "TEXT")
    private String defenseAnswer;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
