package com.internhiring.backend.dto;

import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.User;

import java.time.LocalDateTime;

public record ModeratorJobResponse(
        Long id,
        String title,
        String description,
        String company,
        String location,
        String salary,
        String type,
        String status,

        Long recruiterId,
        String recruiterName,

        String employerName,
        String employerEmail,

        // Long reviewedById,
        // String reviewedByName,
        // LocalDateTime reviewedAt,
        // String reviewNote,

        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static ModeratorJobResponse from(Job job) {
        User recruiter = job.getRecruiter();
        // User reviewedBy = job.getReviewedBy();

        return new ModeratorJobResponse(
                job.getId(),
                job.getTitle(),
                job.getDescription(),
                job.getCompany(),
                job.getLocation(),
                job.getSalary(),
                job.getType(),
                job.getStatus() != null ? job.getStatus().name() : null,

                recruiter != null ? recruiter.getId() : null,
                recruiter != null ? getFullName(recruiter) : null,

                job.getEmployerName(),
                job.getEmployerEmail(),

                // reviewedBy != null ? reviewedBy.getId() : null,
                // reviewedBy != null ? getFullName(reviewedBy) : null,
                // job.getReviewedAt(),
                // job.getReviewNote(),

                job.getCreatedAt(),
                job.getUpdatedAt()
        );
    }

    private static String getFullName(User user) {
        String firstName = user.getFirstName() != null ? user.getFirstName() : "";
        String lastName = user.getLastName() != null ? user.getLastName() : "";
        String fullName = (firstName + " " + lastName).trim();

        return fullName.isBlank() ? user.getEmail() : fullName;
    }
}