package com.internhiring.backend.dto;

public record SlaMetricsResponse(
        Double onTimeRatePercent,
        Double avgResponseHours,
        int totalEvaluated,
        int onTimeCount,
        int overdueActiveCount,
        boolean postingBlockedBySla,
        Integer slaDays,
        Boolean blindModeEnabled
) {
}
