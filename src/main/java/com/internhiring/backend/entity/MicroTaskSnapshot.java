package com.internhiring.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "micro_task_snapshots",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_micro_task_snapshots_submission_seq",
                columnNames = {"submission_id", "seq_no"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MicroTaskSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_id", nullable = false)
    private MicroTaskSubmission submission;

    @Column(name = "seq_no", nullable = false)
    private int seqNo;

    @Column(name = "captured_at", nullable = false)
    private LocalDateTime capturedAt;

    @Column(name = "content_length", nullable = false)
    private int contentLength;

    @Column(name = "delta_chars", nullable = false)
    private int deltaChars;

    @Column(name = "paste_events_delta", nullable = false, columnDefinition = "integer default 0")
    private int pasteEventsDelta = 0;

    @Column(name = "max_paste_chars_delta", nullable = false, columnDefinition = "integer default 0")
    private int maxPasteCharsDelta = 0;

    @Column(name = "tab_switches_delta", nullable = false, columnDefinition = "integer default 0")
    private int tabSwitchesDelta = 0;

    @Column(name = "content_snapshot", columnDefinition = "TEXT")
    private String contentSnapshot;
}
