package com.commitguard.analyzer;

import com.commitguard.analyzer.CommitMetadata.ChangeType;
import com.commitguard.analyzer.CommitMetadata.FileChange;
import com.commitguard.analyzer.HotspotResult.HotspotLevel;
import com.commitguard.config.AnalysisConfig;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Calculates file hotspot scores using the weighted formula:
 * {@code H = 0.5 * F + 0.3 * R + 0.2 * C}
 * where F, R, and C are normalized (0-100) change frequency, recent change frequency,
 * and unique contributor count respectively.
 */
@Component
public class HotspotAnalyzer {

    private final AnalysisConfig analysisConfig;

    public HotspotAnalyzer(AnalysisConfig analysisConfig) {
        this.analysisConfig = analysisConfig;
    }

    public List<HotspotResult> analyze(List<CommitMetadata> commits) {
        return analyze(commits, Instant.now());
    }

    public List<HotspotResult> analyze(List<CommitMetadata> commits, Instant referenceTime) {
        if (commits == null || commits.isEmpty()) {
            return List.of();
        }

        Instant recentCutoff = referenceTime.minus(analysisConfig.getRecentWindowDays(), ChronoUnit.DAYS);
        Map<String, FileAccumulator> accumulators = new HashMap<>();

        for (CommitMetadata commit : commits) {
            boolean isRecent = commit.committedAt() != null && !commit.committedAt().isBefore(recentCutoff);
            String contributorKey = normalizeContributor(commit);
            Set<String> filesInCommit = new HashSet<>();

            for (FileChange change : commit.fileChanges()) {
                String path = change.filePath();
                if (path == null || path.isBlank() || analysisConfig.isExcludedPath(path)) {
                    continue;
                }

                FileAccumulator acc = accumulators.computeIfAbsent(path, ignored -> new FileAccumulator());
                // Ensure each file is counted at most once per commit even if multiple diff entries reference it
                if (filesInCommit.add(path)) {
                    acc.changeCount++;
                    if (isRecent) {
                        acc.recentChangeCount++;
                    }
                    acc.contributors.add(contributorKey);
                }

                acc.totalInsertions += change.insertions();
                acc.totalDeletions += change.deletions();

                if (commit.committedAt() != null
                        && (acc.lastModifiedAt == null || commit.committedAt().isAfter(acc.lastModifiedAt))) {
                    acc.lastModifiedAt = commit.committedAt();
                    acc.deletedInLatest = (change.changeType() == ChangeType.DELETED);
                }
            }
        }

        if (accumulators.isEmpty()) {
            return List.of();
        }

        int maxChanges = accumulators.values().stream().mapToInt(a -> a.changeCount).max().orElse(1);
        int maxRecent = accumulators.values().stream().mapToInt(a -> a.recentChangeCount).max().orElse(0);
        int maxContributors = accumulators.values().stream().mapToInt(a -> a.contributors.size()).max().orElse(1);

        List<HotspotResult> results = new ArrayList<>(accumulators.size());
        for (Map.Entry<String, FileAccumulator> entry : accumulators.entrySet()) {
            String path = entry.getKey();
            FileAccumulator acc = entry.getValue();

            double normalizedFrequency = normalize(acc.changeCount, maxChanges);
            double normalizedRecent = normalize(acc.recentChangeCount, maxRecent);
            double normalizedContributors = normalize(acc.contributors.size(), maxContributors);

            double rawScore = 0.5 * normalizedFrequency
                    + 0.3 * normalizedRecent
                    + 0.2 * normalizedContributors;
            double clampedScore = Math.min(100.0, Math.max(0.0, roundToTwoDecimals(rawScore)));
            HotspotLevel level = HotspotLevel.fromScore(clampedScore);

            results.add(new HotspotResult(
                    path,
                    acc.changeCount,
                    acc.recentChangeCount,
                    acc.contributors.size(),
                    acc.totalInsertions,
                    acc.totalDeletions,
                    acc.lastModifiedAt,
                    clampedScore,
                    level,
                    acc.deletedInLatest
            ));
        }

        results.sort(Comparator.comparingDouble(HotspotResult::hotspotScore)
                .thenComparingInt(HotspotResult::changeCount)
                .reversed()
                .thenComparing(HotspotResult::filePath));

        return results;
    }

    public List<FileMetrics> summarizeMetrics(List<HotspotResult> hotspots) {
        return hotspots.stream()
                .map(h -> new FileMetrics(
                        h.filePath(),
                        h.changeCount(),
                        h.recentChangeCount(),
                        h.contributorCount(),
                        h.totalInsertions(),
                        h.totalDeletions(),
                        h.lastModifiedAt(),
                        h.deletedInLatest()
                ))
                .toList();
    }

    private double normalize(int value, int max) {
        if (max <= 0 || value <= 0) {
            return 0.0;
        }
        return (value * 100.0) / max;
    }

    private double roundToTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private String normalizeContributor(CommitMetadata commit) {
        if (commit.authorEmail() != null && !commit.authorEmail().isBlank()) {
            return commit.authorEmail().trim().toLowerCase(Locale.ROOT);
        }
        if (commit.authorName() != null && !commit.authorName().isBlank()) {
            return commit.authorName().trim().toLowerCase(Locale.ROOT);
        }
        return "unknown";
    }

    private static final class FileAccumulator {
        int changeCount = 0;
        int recentChangeCount = 0;
        int totalInsertions = 0;
        int totalDeletions = 0;
        Instant lastModifiedAt = null;
        boolean deletedInLatest = false;
        final Set<String> contributors = new HashSet<>();
    }
}
