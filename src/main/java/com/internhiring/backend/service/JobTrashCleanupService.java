package com.internhiring.backend.service;

import com.internhiring.backend.entity.Job;
import com.internhiring.backend.repository.JobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class JobTrashCleanupService {

    private static final int TRASH_RETENTION_DAYS = 7;

    private final JobRepository jobRepository;

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void deleteExpiredTrashedJobs() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(TRASH_RETENTION_DAYS);
        List<Job> expiredJobs = jobRepository.findByDeletedAtBefore(cutoff);

        if (expiredJobs.isEmpty()) {
            return;
        }

        jobRepository.deleteAll(expiredJobs);
        log.info("Permanently deleted {} job posts that stayed in trash for more than {} days",
                expiredJobs.size(),
                TRASH_RETENTION_DAYS);
    }

    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public void hideExpiredJobs() {
        int updated = jobRepository.hideExpiredJobs(LocalDate.now());
        if (updated > 0) {
            log.info("Auto-hidden {} expired job posts", updated);
        }
    }
}
