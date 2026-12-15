package com.internhiring.backend.service;

import com.internhiring.backend.entity.AuthenticityLevel;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.MicroTaskSnapshot;
import com.internhiring.backend.entity.MicroTaskSubmission;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
public class AuthenticityAnalyzer {

    public static final String FLAG_LARGE_PASTE_BURST = "LARGE_PASTE_BURST";
    public static final String FLAG_FREQUENT_TAB_SWITCH = "FREQUENT_TAB_SWITCH";
    public static final String FLAG_UNNATURAL_SPEED = "UNNATURAL_SPEED";
    public static final String FLAG_DEFENSE_MISSED = "DEFENSE_MISSED";

    public AuthenticityResult analyze(
            JobMicroTask microTask,
            MicroTaskSubmission submission,
            List<MicroTaskSnapshot> snapshots,
            boolean defenseMissed) {
        List<String> flags = new ArrayList<>();

        boolean largePasteBurst = (submission != null && submission.getMaxPasteChars() > 150)
                || (snapshots != null && snapshots.stream()
                        .anyMatch(s -> s != null && (s.getMaxPasteCharsDelta() > 150 || s.getDeltaChars() > 250)));
        if (largePasteBurst) {
            flags.add(FLAG_LARGE_PASTE_BURST);
        }

        if (submission != null && submission.getTotalTabSwitches() > 5) {
            flags.add(FLAG_FREQUENT_TAB_SWITCH);
        }

        int starterLen = (microTask != null && microTask.getStarterCode() != null)
                ? microTask.getStarterCode().length()
                : 0;
        int contentLen = (submission != null && submission.getContent() != null)
                ? submission.getContent().length()
                : 0;
        int netAddedChars = Math.max(0, contentLen - starterLen);

        LocalDateTime effectiveSubmittedAt = (submission != null && submission.getSubmittedAt() != null)
                ? submission.getSubmittedAt()
                : LocalDateTime.now();
        long elapsedSeconds = (submission != null && submission.getStartedAt() != null)
                ? Math.max(0L, Duration.between(submission.getStartedAt(), effectiveSubmittedAt).getSeconds())
                : Long.MAX_VALUE;
        long durationSeconds = (microTask != null ? microTask.getDurationMinutes() : 20) * 60L;
        long incrementalSnapshotCount = snapshots == null
                ? 0L
                : snapshots.stream().filter(s -> s != null && s.getDeltaChars() > 0).count();

        if (netAddedChars > 400
                && elapsedSeconds < (long) (durationSeconds * 0.20)
                && incrementalSnapshotCount < 3) {
            flags.add(FLAG_UNNATURAL_SPEED);
        }

        if (defenseMissed) {
            flags.add(FLAG_DEFENSE_MISSED);
        }

        AuthenticityLevel level;
        if (flags.contains(FLAG_LARGE_PASTE_BURST)
                || flags.contains(FLAG_UNNATURAL_SPEED)
                || flags.contains(FLAG_DEFENSE_MISSED)) {
            level = AuthenticityLevel.LOW;
        } else if (flags.contains(FLAG_FREQUENT_TAB_SWITCH)) {
            level = AuthenticityLevel.MEDIUM;
        } else {
            level = AuthenticityLevel.HIGH;
        }

        return new AuthenticityResult(level, List.copyOf(flags));
    }

    public record AuthenticityResult(AuthenticityLevel level, List<String> flags) {
    }
}
