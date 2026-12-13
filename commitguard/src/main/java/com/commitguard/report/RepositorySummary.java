package com.commitguard.report;

import java.time.Instant;
import java.util.List;

public record RepositorySummary(
        Long repositoryId,
        String repositoryName,
        String localPath,
        String defaultBranch,
        Long latestAnalysisRunId,
        Instant lastAnalyzedAt,
        int totalCommitsAnalyzed,
        int totalContributors,
        int totalHotspots,
        int highHotspots,
        int mediumHotspots,
        int lowHotspots,
        int highRiskCommits,
        int mediumRiskCommits,
        int lowRiskCommits,
        double averageRiskScore,
        List<ContributorStat> contributors
) {
    public record ContributorStat(
            String author,
            String authorEmail,
            int commitCount,
            int totalInsertions,
            int totalDeletions
    ) {
    }
}
