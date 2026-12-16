package com.internhiring.backend.exception;

import java.util.List;

public class SlaPostingBlockedException extends RuntimeException {

    private final List<Long> overdueJobIds;
    private final int overdueApplicationCount;
    private final int slaBlockThreshold;

    public SlaPostingBlockedException(
            String message,
            List<Long> overdueJobIds,
            int overdueApplicationCount,
            int slaBlockThreshold) {
        super(message);
        this.overdueJobIds = overdueJobIds == null ? List.of() : List.copyOf(overdueJobIds);
        this.overdueApplicationCount = overdueApplicationCount;
        this.slaBlockThreshold = slaBlockThreshold;
    }

    public List<Long> getOverdueJobIds() {
        return overdueJobIds;
    }

    public int getOverdueApplicationCount() {
        return overdueApplicationCount;
    }

    public int getSlaBlockThreshold() {
        return slaBlockThreshold;
    }
}
