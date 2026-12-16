package com.internhiring.backend.dto;

import java.util.List;

public record RecruiterSlaStatusResponse(
        SlaMetricsResponse slaMetrics,
        int slaBlockThreshold,
        boolean postingBlockedBySla,
        long pendingCount,
        long dueSoonCount,
        long overdueCount,
        List<OverdueJobSummary> overdueJobs
) {
    public record OverdueJobSummary(
            Long jobId,
            String jobTitle,
            long overdueApplicationCount
    ) {
    }
}
