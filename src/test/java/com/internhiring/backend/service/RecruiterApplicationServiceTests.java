package com.internhiring.backend.service;

import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecruiterApplicationServiceTests {

    private final JobApplicationRepository applicationRepository = mock(JobApplicationRepository.class);
    private final JobRepository jobRepository = mock(JobRepository.class);
    private final RecruiterApplicationService service = new RecruiterApplicationService(
            null, null, null, applicationRepository, jobRepository, null, null, null);

    @Test
    void cannotListApplicationsOfAnotherRecruitersJob() {
        when(jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(10L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getApplicationsForJob(10L, 2L)).isInstanceOf(RuntimeException.class);
        verify(applicationRepository, never()).findByJobId(any());
    }

    @Test
    void cannotMoveApplicationBackToPending() {
        when(jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(10L, 2L))
                .thenReturn(Optional.of(new com.internhiring.backend.entity.Job()));

        assertThatThrownBy(() -> service.updateApplicationStatus(10L, 5L, "PENDING", 2L))
                .isInstanceOf(RuntimeException.class);
        verify(applicationRepository, never()).save(any());
    }

    @Test
    void cannotUpdateApplicationOfAnotherRecruitersJob() {
        when(jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(10L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateApplicationStatus(10L, 5L, "ACCEPTED", 2L))
                .isInstanceOf(RuntimeException.class);
        verify(applicationRepository, never()).findById(any());
        verify(applicationRepository, never()).save(any());
    }
}
