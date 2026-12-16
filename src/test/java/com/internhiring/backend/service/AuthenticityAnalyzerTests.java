package com.internhiring.backend.service;

import com.internhiring.backend.entity.AuthenticityLevel;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.MicroTaskSnapshot;
import com.internhiring.backend.entity.MicroTaskSubmission;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AuthenticityAnalyzerTests {

    private final AuthenticityAnalyzer analyzer = new AuthenticityAnalyzer();

    @Test
    void cleanIncrementalSubmissionWithDefenseReturnsHighAndNoFlags() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 7, 1, 10, 0, 0);
        JobMicroTask task = microTask(20, "// starter\n");
        MicroTaskSubmission submission = submission(startedAt, startedAt.plusMinutes(12), "x".repeat(450), 0, 2);

        List<MicroTaskSnapshot> snapshots = List.of(
                snapshot(1, 120, 109, 0),
                snapshot(2, 240, 120, 0),
                snapshot(3, 350, 110, 0),
                snapshot(4, 450, 100, 0)
        );

        AuthenticityAnalyzer.AuthenticityResult result = analyzer.analyze(task, submission, snapshots, false);

        assertThat(result.level()).isEqualTo(AuthenticityLevel.HIGH);
        assertThat(result.flags()).isEmpty();
    }

    @Test
    void tabSwitchBoundaryFiveIsHighAndSixIsMediumWithFrequentTabSwitch() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 7, 1, 10, 0, 0);
        JobMicroTask task = microTask(20, "");
        List<MicroTaskSnapshot> cleanSnapshots = List.of(
                snapshot(1, 100, 100, 0),
                snapshot(2, 200, 100, 0),
                snapshot(3, 300, 100, 0)
        );

        MicroTaskSubmission fiveSwitches = submission(startedAt, startedAt.plusMinutes(10), "a".repeat(300), 0, 5);
        AuthenticityAnalyzer.AuthenticityResult resultAtFive = analyzer.analyze(task, fiveSwitches, cleanSnapshots, false);
        assertThat(resultAtFive.level()).isEqualTo(AuthenticityLevel.HIGH);
        assertThat(resultAtFive.flags()).isEmpty();

        MicroTaskSubmission sixSwitches = submission(startedAt, startedAt.plusMinutes(10), "a".repeat(300), 0, 6);
        AuthenticityAnalyzer.AuthenticityResult resultAtSix = analyzer.analyze(task, sixSwitches, cleanSnapshots, false);
        assertThat(resultAtSix.level()).isEqualTo(AuthenticityLevel.MEDIUM);
        assertThat(resultAtSix.flags()).containsExactly(AuthenticityAnalyzer.FLAG_FREQUENT_TAB_SWITCH);
    }

    @Test
    void largePasteBurstTriggeredBySubmissionMaxPasteSnapshotPasteOrSnapshotDelta() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 7, 1, 10, 0, 0);
        JobMicroTask task = microTask(20, "");

        // Boundary: 150 paste chars and 250 delta chars -> still HIGH
        MicroTaskSubmission boundarySub = submission(startedAt, startedAt.plusMinutes(10), "a".repeat(250), 150, 0);
        AuthenticityAnalyzer.AuthenticityResult boundaryResult = analyzer.analyze(
                task, boundarySub, List.of(snapshot(1, 250, 250, 150)), false);
        assertThat(boundaryResult.level()).isEqualTo(AuthenticityLevel.HIGH);
        assertThat(boundaryResult.flags()).isEmpty();

        // Trigger 1: submission.maxPasteChars > 150
        MicroTaskSubmission subPaste = submission(startedAt, startedAt.plusMinutes(10), "a".repeat(200), 151, 0);
        AuthenticityAnalyzer.AuthenticityResult r1 = analyzer.analyze(
                task, subPaste, List.of(snapshot(1, 200, 100, 100)), false);
        assertThat(r1.level()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(r1.flags()).containsExactly(AuthenticityAnalyzer.FLAG_LARGE_PASTE_BURST);

        // Trigger 2: snapshot.maxPasteCharsDelta > 150
        MicroTaskSubmission snapPasteSub = submission(startedAt, startedAt.plusMinutes(10), "a".repeat(200), 0, 0);
        AuthenticityAnalyzer.AuthenticityResult r2 = analyzer.analyze(
                task, snapPasteSub, List.of(snapshot(1, 200, 100, 151)), false);
        assertThat(r2.level()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(r2.flags()).containsExactly(AuthenticityAnalyzer.FLAG_LARGE_PASTE_BURST);

        // Trigger 3: snapshot.deltaChars > 250
        MicroTaskSubmission snapDeltaSub = submission(startedAt, startedAt.plusMinutes(10), "a".repeat(251), 0, 0);
        AuthenticityAnalyzer.AuthenticityResult r3 = analyzer.analyze(
                task, snapDeltaSub, List.of(snapshot(1, 251, 251, 0)), false);
        assertThat(r3.level()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(r3.flags()).containsExactly(AuthenticityAnalyzer.FLAG_LARGE_PASTE_BURST);
    }

    @Test
    void unnaturalSpeedFlagsFastSparseWritingAndRespectsIncrementalSnapshotsAndStarterCode() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 7, 1, 10, 0, 0);
        // 20 minutes = 1200s -> 20% threshold = 240s
        JobMicroTask shortStarterTask = microTask(20, "1234567890"); // 10 chars

        // Net added = 420 - 10 = 410 (> 400), elapsed = 120s (< 240s), incremental snapshots = 2 (< 3)
        // Each snapshot delta <= 250 so LARGE_PASTE_BURST does NOT trigger
        MicroTaskSubmission fastSparse = submission(startedAt, startedAt.plusSeconds(120), "a".repeat(420), 0, 0);
        List<MicroTaskSnapshot> twoSnapshots = List.of(
                snapshot(1, 215, 205, 0),
                snapshot(2, 420, 205, 0)
        );
        AuthenticityAnalyzer.AuthenticityResult flagged = analyzer.analyze(shortStarterTask, fastSparse, twoSnapshots, false);
        assertThat(flagged.level()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(flagged.flags()).containsExactly(AuthenticityAnalyzer.FLAG_UNNATURAL_SPEED);

        // Same speed & net chars, but 3 incremental snapshots (>= 3) -> NOT flagged
        List<MicroTaskSnapshot> threeSnapshots = List.of(
                snapshot(1, 150, 140, 0),
                snapshot(2, 290, 140, 0),
                snapshot(3, 420, 130, 0)
        );
        AuthenticityAnalyzer.AuthenticityResult notFlaggedBySnapshots =
                analyzer.analyze(shortStarterTask, fastSparse, threeSnapshots, false);
        assertThat(notFlaggedBySnapshots.level()).isEqualTo(AuthenticityLevel.HIGH);
        assertThat(notFlaggedBySnapshots.flags()).doesNotContain(AuthenticityAnalyzer.FLAG_UNNATURAL_SPEED);

        // Large starterCode (300 chars) + content (700 chars) -> netAddedChars = 400 (<= 400) -> NOT flagged
        JobMicroTask largeStarterTask = microTask(20, "s".repeat(300));
        MicroTaskSubmission largeStarterSub = submission(startedAt, startedAt.plusSeconds(100), "a".repeat(700), 0, 0);
        List<MicroTaskSnapshot> twoSmallDeltas = List.of(
                snapshot(1, 500, 200, 0),
                snapshot(2, 700, 200, 0)
        );
        AuthenticityAnalyzer.AuthenticityResult notFlaggedByStarter =
                analyzer.analyze(largeStarterTask, largeStarterSub, twoSmallDeltas, false);
        assertThat(notFlaggedByStarter.level()).isEqualTo(AuthenticityLevel.HIGH);
        assertThat(notFlaggedByStarter.flags()).doesNotContain(AuthenticityAnalyzer.FLAG_UNNATURAL_SPEED);

        // Boundary elapsed == 20% (240s, not strictly < 240s) -> NOT flagged
        MicroTaskSubmission boundaryTimeSub = submission(startedAt, startedAt.plusSeconds(240), "a".repeat(420), 0, 0);
        AuthenticityAnalyzer.AuthenticityResult notFlaggedByTime =
                analyzer.analyze(shortStarterTask, boundaryTimeSub, twoSnapshots, false);
        assertThat(notFlaggedByTime.level()).isEqualTo(AuthenticityLevel.HIGH);
        assertThat(notFlaggedByTime.flags()).doesNotContain(AuthenticityAnalyzer.FLAG_UNNATURAL_SPEED);
    }

    @Test
    void defenseMissedFlagsLowEvenWhenSubmissionIsClean() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 7, 1, 10, 0, 0);
        JobMicroTask task = microTask(20, "");
        MicroTaskSubmission submission = submission(startedAt, startedAt.plusMinutes(10), "clean code", 0, 1);

        AuthenticityAnalyzer.AuthenticityResult result = analyzer.analyze(
                task, submission, List.of(snapshot(1, 10, 10, 0)), true);

        assertThat(result.level()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(result.flags()).containsExactly(AuthenticityAnalyzer.FLAG_DEFENSE_MISSED);
    }

    @Test
    void combinesMultipleFlagsAndReturnsLow() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 7, 1, 10, 0, 0);
        JobMicroTask task = microTask(20, "");
        MicroTaskSubmission suspicious = submission(startedAt, startedAt.plusMinutes(10), "p".repeat(350), 220, 8);
        List<MicroTaskSnapshot> snapshots = List.of(snapshot(1, 350, 350, 220));

        AuthenticityAnalyzer.AuthenticityResult result = analyzer.analyze(task, suspicious, snapshots, true);

        assertThat(result.level()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(result.flags()).containsExactlyInAnyOrder(
                AuthenticityAnalyzer.FLAG_LARGE_PASTE_BURST,
                AuthenticityAnalyzer.FLAG_FREQUENT_TAB_SWITCH,
                AuthenticityAnalyzer.FLAG_DEFENSE_MISSED
        );
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static JobMicroTask microTask(int durationMinutes, String starterCode) {
        JobMicroTask task = new JobMicroTask();
        task.setDurationMinutes(durationMinutes);
        task.setStarterCode(starterCode);
        return task;
    }

    private static MicroTaskSubmission submission(
            LocalDateTime startedAt,
            LocalDateTime submittedAt,
            String content,
            int maxPasteChars,
            int totalTabSwitches) {
        MicroTaskSubmission sub = new MicroTaskSubmission();
        sub.setStartedAt(startedAt);
        sub.setDeadlineAt(startedAt.plusMinutes(20));
        sub.setSubmittedAt(submittedAt);
        sub.setContent(content);
        sub.setMaxPasteChars(maxPasteChars);
        sub.setTotalTabSwitches(totalTabSwitches);
        return sub;
    }

    private static MicroTaskSnapshot snapshot(int seqNo, int contentLength, int deltaChars, int maxPasteCharsDelta) {
        MicroTaskSnapshot snap = new MicroTaskSnapshot();
        snap.setSeqNo(seqNo);
        snap.setContentLength(contentLength);
        snap.setDeltaChars(deltaChars);
        snap.setMaxPasteCharsDelta(maxPasteCharsDelta);
        return snap;
    }
}
