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
        String experience,
        String status,
        boolean hidden,
        Long recruiterId,
        String recruiterName,
        String employerName,
        String employerEmail,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ModeratorJobResponse from(Job job) {
        User recruiter = job.getRecruiter();

        return new ModeratorJobResponse(
                job.getId(),
                job.getTitle(),
                job.getDescription(),
                job.getCompany(),
                job.getLocation(),
                job.getSalary(),
                job.getType(),
                job.getExperience(),
                job.getStatus() != null ? job.getStatus().name() : null,
                job.isHidden(),
                recruiter != null ? recruiter.getId() : null,
                recruiter != null ? fullName(recruiter) : null,
                job.getEmployerName(),
                job.getEmployerEmail(),
                job.getCreatedAt(),
                job.getUpdatedAt()
        );
    }

    private static String fullName(User user) {
        String firstName = user.getFirstName() != null ? user.getFirstName() : "";
        String lastName = user.getLastName() != null ? user.getLastName() : "";
        String fullName = (firstName + " " + lastName).trim();

        return fullName.isBlank() ? user.getEmail() : fullName;
    }
}
