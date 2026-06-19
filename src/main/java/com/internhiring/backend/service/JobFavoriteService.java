package com.internhiring.backend.service;

import com.internhiring.backend.dto.JobResponse;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobFavorite;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.repository.JobFavoriteRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class JobFavoriteService {

    private final JobFavoriteRepository favoriteRepository;
    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final JobService jobService;

    @Transactional(readOnly = true)
    public List<JobResponse> getMyFavorites(Long candidateId) {
        return favoriteRepository.findByCandidateIdOrderByCreatedAtDesc(candidateId).stream()
                .map(JobFavorite::getJob)
                .filter(this::isPublicJob)
                .map(jobService::toPublicResponse)
                .toList();
    }

    @Transactional
    public JobResponse addFavorite(Long jobId, Long candidateId) {
        Job job = findPublicJob(jobId);
        User candidate = userRepository.findById(candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate not found: " + candidateId));

        if (!favoriteRepository.existsByJobIdAndCandidateId(jobId, candidateId)) {
            JobFavorite favorite = new JobFavorite();
            favorite.setJob(job);
            favorite.setCandidate(candidate);
            favoriteRepository.save(favorite);
            jobRepository.incrementFavoriteCount(jobId);
        }

        return jobService.toPublicResponse(findPublicJob(jobId));
    }

    @Transactional
    public JobResponse removeFavorite(Long jobId, Long candidateId) {
        Job job = findPublicJob(jobId);
        favoriteRepository.findByJobIdAndCandidateId(jobId, candidateId).ifPresent((favorite) -> {
            favoriteRepository.delete(favorite);
            jobRepository.decrementFavoriteCount(jobId);
        });

        return jobService.toPublicResponse(findPublicJob(job.getId()));
    }

    private Job findPublicJob(Long id) {
        Job job = jobRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
        if (!isPublicJob(job)) {
            throw new ResourceNotFoundException("Job not found: " + id);
        }
        return job;
    }

    private boolean isPublicJob(Job job) {
        return job.getDeletedAt() == null && !job.isHidden() && job.getStatus() == JobStatus.APPROVED;
    }
}
