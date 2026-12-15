package com.internhiring.backend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.internhiring.backend.entity.BlindScreeningMode;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CandidateApplicationResponse {
    private Long id;
    private Long jobId;
    private String jobTitle;
    private String company;
    private String location;
    private String salary;
    private String currency;
    private String mode;
    private String jobType;
    private String experience;
    private Long applicantId;
    private String applicantName;
    private String applicantEmail;
    private String appliedCvUrl;
    private String status;
    private LocalDateTime appliedAt;
    private String anonymousCode;
    @JsonProperty("isBlind")
    private boolean blind;
    private LocalDateTime slaDeadlineAt;
    private LocalDateTime slaOverdueAt;
    private LocalDateTime firstRespondedAt;
    private Boolean slaMet;
    @JsonProperty("isOverdue")
    private boolean overdue;
    private List<String> rejectionTags;
    private String rejectionNote;
    private MicroTaskSubmissionSummaryResponse microTaskSummary;
    private BlindScreeningMode blindScreeningMode;
    private Boolean hasBlindCv;
    private VivaProofSummaryResponse vivaSummary;

    public CandidateApplicationResponse(
            Long id,
            Long jobId,
            String jobTitle,
            String company,
            String location,
            String salary,
            String currency,
            String mode,
            String jobType,
            String experience,
            Long applicantId,
            String applicantName,
            String applicantEmail,
            String appliedCvUrl,
            String status,
            LocalDateTime appliedAt,
            String anonymousCode,
            boolean blind,
            LocalDateTime slaDeadlineAt,
            LocalDateTime slaOverdueAt,
            LocalDateTime firstRespondedAt,
            Boolean slaMet,
            boolean overdue,
            List<String> rejectionTags,
            String rejectionNote,
            MicroTaskSubmissionSummaryResponse microTaskSummary
    ) {
        this(id, jobId, jobTitle, company, location, salary, currency, mode, jobType, experience,
                applicantId, applicantName, applicantEmail, appliedCvUrl, status, appliedAt,
                anonymousCode, blind, slaDeadlineAt, slaOverdueAt, firstRespondedAt, slaMet,
                overdue, rejectionTags, rejectionNote, microTaskSummary, null, null, null);
    }

    public CandidateApplicationResponse(
            Long id,
            Long jobId,
            String jobTitle,
            String company,
            String location,
            String salary,
            String currency,
            String mode,
            String jobType,
            String experience,
            Long applicantId,
            String applicantName,
            String applicantEmail,
            String appliedCvUrl,
            String status,
            LocalDateTime appliedAt
    ) {
        this.id = id;
        this.jobId = jobId;
        this.jobTitle = jobTitle;
        this.company = company;
        this.location = location;
        this.salary = salary;
        this.currency = currency;
        this.mode = mode;
        this.jobType = jobType;
        this.experience = experience;
        this.applicantId = applicantId;
        this.applicantName = applicantName;
        this.applicantEmail = applicantEmail;
        this.appliedCvUrl = appliedCvUrl;
        this.status = status;
        this.appliedAt = appliedAt;
    }

    public CandidateApplicationResponse(
            Long id,
            Long jobId,
            String jobTitle,
            String company,
            String location,
            String salary,
            String currency,
            String mode,
            String jobType,
            String experience,
            Long applicantId,
            String applicantName,
            String applicantEmail,
            String appliedCvUrl,
            String status,
            LocalDateTime appliedAt,
            String anonymousCode,
            boolean blind,
            LocalDateTime slaDeadlineAt,
            LocalDateTime slaOverdueAt,
            LocalDateTime firstRespondedAt,
            Boolean slaMet,
            boolean overdue,
            List<String> rejectionTags,
            String rejectionNote
    ) {
        this(id, jobId, jobTitle, company, location, salary, currency, mode, jobType, experience,
                applicantId, applicantName, applicantEmail, appliedCvUrl, status, appliedAt);
        this.anonymousCode = anonymousCode;
        this.blind = blind;
        this.slaDeadlineAt = slaDeadlineAt;
        this.slaOverdueAt = slaOverdueAt;
        this.firstRespondedAt = firstRespondedAt;
        this.slaMet = slaMet;
        this.overdue = overdue;
        this.rejectionTags = rejectionTags;
        this.rejectionNote = rejectionNote;
    }
}