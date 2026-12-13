package com.commitguard.report;

import com.commitguard.analyzer.FileRelationship;
import com.commitguard.analyzer.HotspotResult.HotspotLevel;
import com.commitguard.dto.response.CoChangeResponse;
import com.commitguard.dto.response.HotspotResponse;
import com.commitguard.dto.response.RiskAssessmentResponse;
import com.commitguard.entity.AnalysisRunEntity;
import com.commitguard.entity.CommitEntity;
import com.commitguard.entity.FileMetricEntity;
import com.commitguard.entity.RepositoryEntity;
import com.commitguard.entity.RiskAssessmentEntity;
import com.commitguard.entity.RiskFactorDetails;
import com.commitguard.report.RepositorySummary.ContributorStat;
import com.commitguard.risk.RiskFactor;
import com.commitguard.risk.RiskLevel;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds consolidated repository health reports ({@link RepositorySummary}, {@link ReportDTO})
 * and exports structured RFC-4180 CSV reports.
 */
@Component
public class ReportGenerator {

    public static final String HEURISTIC_DISCLAIMER =
            "CommitGuard risk scores are heuristic review-priority indicators, not defect-probability predictions.";

    private static final int TOP_HOTSPOTS_LIMIT = 20;

    public RepositorySummary buildSummary(
            RepositoryEntity repository,
            AnalysisRunEntity run,
            List<CommitEntity> commits,
            List<FileMetricEntity> metrics,
            List<RiskAssessmentEntity> assessments
    ) {
        List<ContributorStat> contributors = aggregateContributors(commits);

        int highHotspots = 0;
        int mediumHotspots = 0;
        int lowHotspots = 0;
        for (FileMetricEntity metric : metrics) {
            if (metric.getHotspotLevel() == HotspotLevel.HIGH) {
                highHotspots++;
            } else if (metric.getHotspotLevel() == HotspotLevel.MEDIUM) {
                mediumHotspots++;
            } else {
                lowHotspots++;
            }
        }

        int highRisk = 0;
        int mediumRisk = 0;
        int lowRisk = 0;
        long totalRiskScore = 0;
        for (RiskAssessmentEntity assessment : assessments) {
            totalRiskScore += assessment.getRiskScore();
            if (assessment.getRiskLevel() == RiskLevel.HIGH) {
                highRisk++;
            } else if (assessment.getRiskLevel() == RiskLevel.MEDIUM) {
                mediumRisk++;
            } else {
                lowRisk++;
            }
        }

        double avgRisk = assessments.isEmpty()
                ? 0.0
                : Math.round(((double) totalRiskScore / assessments.size()) * 100.0) / 100.0;

        int commitsAnalyzed = run.getCommitsAnalyzed() != null ? run.getCommitsAnalyzed() : commits.size();

        return new RepositorySummary(
                repository.getId(),
                repository.getName(),
                repository.getLocalPath(),
                repository.getDefaultBranch(),
                run.getId(),
                run.getEndTime() != null ? run.getEndTime() : repository.getLastAnalyzedAt(),
                commitsAnalyzed,
                contributors.size(),
                metrics.size(),
                highHotspots,
                mediumHotspots,
                lowHotspots,
                highRisk,
                mediumRisk,
                lowRisk,
                avgRisk,
                contributors
        );
    }

    public ReportDTO buildReport(
            RepositoryEntity repository,
            AnalysisRunEntity run,
            List<CommitEntity> commits,
            List<FileMetricEntity> metrics,
            List<RiskAssessmentEntity> assessments,
            List<FileRelationship> coChanges
    ) {
        RepositorySummary summary = buildSummary(repository, run, commits, metrics, assessments);

        List<HotspotResponse> topHotspots = metrics.stream()
                .limit(TOP_HOTSPOTS_LIMIT)
                .map(this::toHotspotResponse)
                .toList();

        List<RiskAssessmentResponse> highRiskCommits = assessments.stream()
                .filter(a -> a.getRiskLevel() == RiskLevel.HIGH)
                .map(this::toRiskResponse)
                .toList();

        Map<String, Integer> riskDistribution = new LinkedHashMap<>();
        riskDistribution.put(RiskLevel.HIGH.name(), summary.highRiskCommits());
        riskDistribution.put(RiskLevel.MEDIUM.name(), summary.mediumRiskCommits());
        riskDistribution.put(RiskLevel.LOW.name(), summary.lowRiskCommits());

        Set<String> criticalFiles = new LinkedHashSet<>();
        for (RiskAssessmentEntity assessment : assessments) {
            RiskFactorDetails details = assessment.getFactorDetails();
            if (details != null && details.criticalFilesTouched() != null) {
                criticalFiles.addAll(details.criticalFilesTouched());
            }
        }

        List<CoChangeResponse> coChangeResponses = coChanges.stream()
                .map(r -> new CoChangeResponse(
                        r.fileA(),
                        r.fileB(),
                        r.coChangeCount(),
                        r.fileACommitCount(),
                        r.fileBCommitCount(),
                        r.unionCommitCount(),
                        r.jaccardSimilarity()
                ))
                .toList();

        List<String> recommendations = buildRecommendations(
                summary,
                topHotspots,
                highRiskCommits,
                List.copyOf(criticalFiles),
                coChangeResponses
        );

        return new ReportDTO(
                summary,
                Instant.now(),
                HEURISTIC_DISCLAIMER,
                topHotspots,
                highRiskCommits,
                riskDistribution,
                List.copyOf(criticalFiles),
                coChangeResponses,
                recommendations
        );
    }

    public String toCsv(ReportDTO report) {
        StringBuilder sb = new StringBuilder();
        sb.append("Section,Item,Secondary,Metric1,Metric2,Metric3,Details\n");

        RepositorySummary s = report.summary();
        appendCsvRow(sb, "SUMMARY", s.repositoryName(), s.defaultBranch(),
                String.valueOf(s.totalCommitsAnalyzed()),
                String.valueOf(s.totalContributors()),
                String.valueOf(s.averageRiskScore()),
                "Run #" + s.latestAnalysisRunId() + " | " + HEURISTIC_DISCLAIMER);

        for (Map.Entry<String, Integer> entry : report.riskDistribution().entrySet()) {
            appendCsvRow(sb, "RISK_DISTRIBUTION", entry.getKey(), "",
                    String.valueOf(entry.getValue()), "", "", "Commits in risk tier");
        }

        for (ContributorStat c : s.contributors()) {
            appendCsvRow(sb, "CONTRIBUTOR", c.author(), c.authorEmail(),
                    String.valueOf(c.commitCount()),
                    String.valueOf(c.totalInsertions()),
                    String.valueOf(c.totalDeletions()),
                    "Commits / Insertions / Deletions");
        }

        for (HotspotResponse h : report.topHotspots()) {
            appendCsvRow(sb, "HOTSPOT", h.filePath(), h.hotspotLevel(),
                    String.valueOf(h.hotspotScore()),
                    String.valueOf(h.changeCount()),
                    String.valueOf(h.contributorCount()),
                    "Recent changes: " + h.recentChangeCount());
        }

        for (RiskAssessmentResponse r : report.highRiskCommits()) {
            String reasonsJoined = r.reasons() != null ? String.join(" | ", r.reasons()) : "";
            appendCsvRow(sb, "HIGH_RISK_COMMIT", r.commitHash(), r.riskLevel(),
                    String.valueOf(r.riskScore()), r.author(), "", reasonsJoined);
        }

        for (CoChangeResponse cc : report.coChangeRelationships()) {
            appendCsvRow(sb, "CO_CHANGE", cc.fileA(), cc.fileB(),
                    String.valueOf(cc.jaccardSimilarity()),
                    String.valueOf(cc.coChangeCount()),
                    String.valueOf(cc.unionCommitCount()),
                    "Jaccard / Shared commits / Union commits");
        }

        for (String criticalFile : report.criticalFilesModified()) {
            appendCsvRow(sb, "CRITICAL_FILE", criticalFile, "", "", "", "", "Matched critical file rule");
        }

        for (String rec : report.reviewRecommendations()) {
            appendCsvRow(sb, "RECOMMENDATION", rec, "", "", "", "", "");
        }

        return sb.toString();
    }

    public HotspotResponse toHotspotResponse(FileMetricEntity entity) {
        return new HotspotResponse(
                entity.getFilePath(),
                entity.getChangeCount(),
                entity.getRecentChangeCount(),
                entity.getContributorCount(),
                entity.getTotalInsertions(),
                entity.getTotalDeletions(),
                entity.getLastModifiedAt(),
                entity.getHotspotScore().doubleValue(),
                entity.getHotspotLevel().name()
        );
    }

    public RiskAssessmentResponse toRiskResponse(RiskAssessmentEntity entity) {
        CommitEntity commit = entity.getCommit();
        RiskFactorDetails details = entity.getFactorDetails();

        Map<String, Integer> factors = new LinkedHashMap<>();
        factors.put(RiskFactor.CHANGE_SIZE.getJsonKey(), details.changeSize());
        factors.put(RiskFactor.HOTSPOT_INVOLVEMENT.getJsonKey(), details.hotspotInvolvement());
        factors.put(RiskFactor.CRITICAL_FILES.getJsonKey(), details.criticalFiles());
        factors.put(RiskFactor.RELATED_FILES.getJsonKey(), details.relatedFiles());
        factors.put(RiskFactor.RECENT_ACTIVITY.getJsonKey(), details.recentActivity());

        return new RiskAssessmentResponse(
                commit.getCommitHash(),
                commit.getAuthor(),
                commit.getMessage(),
                commit.getCommittedAt(),
                entity.getRiskScore(),
                entity.getRiskLevel().name(),
                factors,
                details.criticalFilesTouched() != null ? details.criticalFilesTouched() : List.of(),
                details.reasons() != null ? details.reasons() : List.of(),
                details.recommendation()
        );
    }

    private List<ContributorStat> aggregateContributors(List<CommitEntity> commits) {
        Map<String, ContributorAccumulator> map = new LinkedHashMap<>();
        for (CommitEntity commit : commits) {
            String key = (commit.getAuthorEmail() != null && !commit.getAuthorEmail().isBlank())
                    ? commit.getAuthorEmail().trim().toLowerCase(Locale.ROOT)
                    : commit.getAuthor().trim().toLowerCase(Locale.ROOT);
            ContributorAccumulator acc = map.computeIfAbsent(key, ignored ->
                    new ContributorAccumulator(commit.getAuthor(), commit.getAuthorEmail()));
            acc.commits++;
            acc.insertions += commit.getInsertions();
            acc.deletions += commit.getDeletions();
        }
        return map.values().stream()
                .map(a -> new ContributorStat(a.author, a.email, a.commits, a.insertions, a.deletions))
                .sorted(Comparator.comparingInt(ContributorStat::commitCount).reversed()
                        .thenComparingInt(c -> -(c.totalInsertions() + c.totalDeletions()))
                        .thenComparing(ContributorStat::author))
                .toList();
    }

    private List<String> buildRecommendations(
            RepositorySummary summary,
            List<HotspotResponse> topHotspots,
            List<RiskAssessmentResponse> highRiskCommits,
            List<String> criticalFiles,
            List<CoChangeResponse> coChanges
    ) {
        List<String> recommendations = new ArrayList<>();

        if (!highRiskCommits.isEmpty()) {
            recommendations.add(String.format(
                    "Prioritize manual review for %d HIGH-risk commit(s), starting with %s (score %d/100).",
                    highRiskCommits.size(),
                    abbreviateHash(highRiskCommits.get(0).commitHash()),
                    highRiskCommits.get(0).riskScore()
            ));
        } else {
            recommendations.add("No HIGH-risk commits detected in the latest analysis run; maintain standard peer review.");
        }

        if (summary.highHotspots() > 0 && !topHotspots.isEmpty()) {
            recommendations.add(String.format(
                    "Monitor %d high-activity hotspot file(s), led by %s (score %.2f across %d changes).",
                    summary.highHotspots(),
                    topHotspots.get(0).filePath(),
                    topHotspots.get(0).hotspotScore(),
                    topHotspots.get(0).changeCount()
            ));
        }

        if (!criticalFiles.isEmpty()) {
            recommendations.add(String.format(
                    "Verify configuration, dependency, security, and migration changes across %d critical file(s): %s.",
                    criticalFiles.size(),
                    String.join(", ", criticalFiles.stream().limit(5).toList())
            ));
        }

        if (!coChanges.isEmpty()) {
            CoChangeResponse topPair = coChanges.get(0);
            recommendations.add(String.format(
                    "Check coupled modules when reviewing edits to %s or %s (Jaccard similarity %.2f).",
                    topPair.fileA(),
                    topPair.fileB(),
                    topPair.jaccardSimilarity()
            ));
        }

        return List.copyOf(recommendations);
    }

    private String abbreviateHash(String hash) {
        if (hash == null) {
            return "";
        }
        return hash.length() > 7 ? hash.substring(0, 7) : hash;
    }

    private void appendCsvRow(StringBuilder sb, String... fields) {
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escapeCsv(fields[i]));
        }
        sb.append('\n');
    }

    private String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    private static final class ContributorAccumulator {
        final String author;
        final String email;
        int commits = 0;
        int insertions = 0;
        int deletions = 0;

        ContributorAccumulator(String author, String email) {
            this.author = author;
            this.email = email != null ? email : "";
        }
    }
}
