package com.commitguard.risk;

import com.commitguard.analyzer.CommitMetadata;
import com.commitguard.analyzer.CommitMetadata.FileChange;
import com.commitguard.analyzer.FileRelationship;
import com.commitguard.analyzer.HotspotResult;
import com.commitguard.analyzer.HotspotResult.HotspotLevel;
import com.commitguard.config.AnalysisConfig;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Calculates explainable, heuristic-based review-priority scores (0-100) for commits
 * across five bounded factors:
 * <ul>
 *     <li>Change size (0-25)</li>
 *     <li>Hotspot involvement (0-25)</li>
 *     <li>Critical file modifications (0-20)</li>
 *     <li>Related file co-changes (0-15)</li>
 *     <li>Recent modification frequency (0-15)</li>
 * </ul>
 * Scores prioritize manual code review effort and do not claim to predict defect probability.
 */
@Component
public class RiskScorer {

    private final RiskRuleConfig riskRuleConfig;
    private final AnalysisConfig analysisConfig;

    public RiskScorer(RiskRuleConfig riskRuleConfig, AnalysisConfig analysisConfig) {
        this.riskRuleConfig = riskRuleConfig;
        this.analysisConfig = analysisConfig;
    }

    public List<RiskAssessment> assessAll(
            List<CommitMetadata> commits,
            List<HotspotResult> hotspots,
            List<FileRelationship> coChanges
    ) {
        if (commits == null || commits.isEmpty()) {
            return List.of();
        }
        Map<String, HotspotResult> hotspotByPath = hotspots == null
                ? Map.of()
                : hotspots.stream().collect(Collectors.toMap(
                        HotspotResult::filePath,
                        Function.identity(),
                        (a, b) -> a
                ));
        List<FileRelationship> relationships = coChanges != null ? coChanges : List.of();

        List<RiskAssessment> assessments = new ArrayList<>(commits.size());
        for (CommitMetadata commit : commits) {
            assessments.add(assessCommit(commit, hotspotByPath, relationships));
        }
        return assessments;
    }

    public RiskAssessment assessCommit(
            CommitMetadata commit,
            Map<String, HotspotResult> hotspotByPath,
            List<FileRelationship> coChanges
    ) {
        Set<String> analyzedPaths = new LinkedHashSet<>();
        Set<String> allPaths = new LinkedHashSet<>();
        for (FileChange change : commit.fileChanges()) {
            String path = change.filePath();
            if (path == null || path.isBlank()) {
                continue;
            }
            allPaths.add(path);
            if (!analysisConfig.isExcludedPath(path)) {
                analyzedPaths.add(path);
            }
        }

        // Factor A: Change Size (0-25)
        int totalChangedLines = commit.totalChangedLines();
        int changeSizeScore = scoreChangeSize(totalChangedLines);

        // Factor B: Hotspot Involvement (0-25)
        HotspotScoringDetails hotspotDetails = scoreHotspotInvolvement(analyzedPaths, hotspotByPath);
        int hotspotScore = hotspotDetails.score();

        // Factor C: Critical File Modifications (0-20)
        CriticalFileDetails criticalDetails = scoreCriticalFiles(allPaths);
        int criticalScore = criticalDetails.score();

        // Factor D: Related File Changes (0-15)
        CoChangeDetails coChangeDetails = scoreRelatedFiles(analyzedPaths, coChanges);
        int relatedScore = coChangeDetails.score();

        // Factor E: Recent Modification Frequency (0-15)
        RecentActivityDetails recentDetails = scoreRecentActivity(analyzedPaths, hotspotByPath);
        int recentScore = recentDetails.score();

        int totalScore = clampScore(changeSizeScore + hotspotScore + criticalScore + relatedScore + recentScore);
        RiskLevel riskLevel = RiskLevel.fromScore(
                totalScore,
                riskRuleConfig.getLowMaxScore(),
                riskRuleConfig.getMediumMaxScore()
        );

        String recommendation = buildRecommendation(riskLevel);
        List<String> reasons = buildReasons(
                commit,
                totalChangedLines,
                changeSizeScore,
                hotspotDetails,
                criticalDetails,
                coChangeDetails,
                recentDetails
        );

        Map<String, Integer> factorBreakdown = new LinkedHashMap<>();
        factorBreakdown.put(RiskFactor.CHANGE_SIZE.getJsonKey(), changeSizeScore);
        factorBreakdown.put(RiskFactor.HOTSPOT_INVOLVEMENT.getJsonKey(), hotspotScore);
        factorBreakdown.put(RiskFactor.CRITICAL_FILES.getJsonKey(), criticalScore);
        factorBreakdown.put(RiskFactor.RELATED_FILES.getJsonKey(), relatedScore);
        factorBreakdown.put(RiskFactor.RECENT_ACTIVITY.getJsonKey(), recentScore);

        String summary = String.format("%s RISK — %d/100 (Review priority indicator)", riskLevel.name(), totalScore);
        RiskExplanation explanation = new RiskExplanation(summary, reasons, factorBreakdown, recommendation);

        return new RiskAssessment(
                commit.commitHash(),
                totalScore,
                riskLevel,
                changeSizeScore,
                hotspotScore,
                criticalScore,
                relatedScore,
                recentScore,
                criticalDetails.criticalFiles(),
                explanation,
                recommendation
        );
    }

    public int scoreChangeSize(int totalChangedLines) {
        if (totalChangedLines <= 0) {
            return 0;
        }
        if (totalChangedLines < 50) {
            return 2;
        }
        if (totalChangedLines <= 200) {
            return 8;
        }
        if (totalChangedLines <= 500) {
            return 15;
        }
        if (totalChangedLines <= 1000) {
            return 20;
        }
        return 25;
    }

    public int clampScore(int rawScore) {
        return Math.min(100, Math.max(0, rawScore));
    }

    private HotspotScoringDetails scoreHotspotInvolvement(
            Set<String> analyzedPaths,
            Map<String, HotspotResult> hotspotByPath
    ) {
        if (analyzedPaths.isEmpty() || hotspotByPath == null || hotspotByPath.isEmpty()) {
            return new HotspotScoringDetails(0, 0, 0);
        }

        double weightSum = 0.0;
        int highCount = 0;
        int mediumCount = 0;

        for (String path : analyzedPaths) {
            HotspotResult hotspot = hotspotByPath.get(path);
            if (hotspot == null) {
                continue;
            }
            if (hotspot.hotspotLevel() == HotspotLevel.HIGH) {
                weightSum += 1.0;
                highCount++;
            } else if (hotspot.hotspotLevel() == HotspotLevel.MEDIUM) {
                weightSum += 0.4;
                mediumCount++;
            }
        }

        double ratio = Math.min(1.0, weightSum / analyzedPaths.size());
        int score = clampFactor((int) Math.round(ratio * RiskFactor.HOTSPOT_INVOLVEMENT.getMaxScore()),
                RiskFactor.HOTSPOT_INVOLVEMENT.getMaxScore());
        return new HotspotScoringDetails(score, highCount, mediumCount);
    }

    private CriticalFileDetails scoreCriticalFiles(Set<String> allPaths) {
        List<String> matched = new ArrayList<>();
        int sumWeight = 0;
        for (String path : allPaths) {
            int weight = riskRuleConfig.criticalFileWeight(path);
            if (weight > 0) {
                matched.add(path);
                sumWeight += weight;
            }
        }
        int score = clampFactor(sumWeight, RiskFactor.CRITICAL_FILES.getMaxScore());
        return new CriticalFileDetails(score, List.copyOf(matched));
    }

    private CoChangeDetails scoreRelatedFiles(Set<String> analyzedPaths, List<FileRelationship> coChanges) {
        if (analyzedPaths.size() < 2 || coChanges == null || coChanges.isEmpty()) {
            return new CoChangeDetails(0, 0, 0.0);
        }

        int coupledPairs = 0;
        double maxJaccard = 0.0;

        for (FileRelationship rel : coChanges) {
            if (analyzedPaths.contains(rel.fileA()) && analyzedPaths.contains(rel.fileB())) {
                coupledPairs++;
                if (rel.jaccardSimilarity() > maxJaccard) {
                    maxJaccard = rel.jaccardSimilarity();
                }
            }
        }

        if (coupledPairs == 0) {
            return new CoChangeDetails(0, 0, 0.0);
        }

        int pairComponent = Math.min(10, coupledPairs * 4);
        int strengthBonus = (int) Math.round(maxJaccard * 5.0);
        int score = clampFactor(pairComponent + strengthBonus, RiskFactor.RELATED_FILES.getMaxScore());
        return new CoChangeDetails(score, coupledPairs, maxJaccard);
    }

    private RecentActivityDetails scoreRecentActivity(
            Set<String> analyzedPaths,
            Map<String, HotspotResult> hotspotByPath
    ) {
        if (analyzedPaths.isEmpty() || hotspotByPath == null || hotspotByPath.isEmpty()) {
            return new RecentActivityDetails(0, 0);
        }

        int maxRecentChanges = 0;
        for (String path : analyzedPaths) {
            HotspotResult hotspot = hotspotByPath.get(path);
            if (hotspot != null && hotspot.recentChangeCount() > maxRecentChanges) {
                maxRecentChanges = hotspot.recentChangeCount();
            }
        }

        int score;
        if (maxRecentChanges <= 1) {
            score = 0;
        } else if (maxRecentChanges == 2) {
            score = 4;
        } else if (maxRecentChanges <= 4) {
            score = 8;
        } else if (maxRecentChanges <= 7) {
            score = 12;
        } else {
            score = 15;
        }

        return new RecentActivityDetails(
                clampFactor(score, RiskFactor.RECENT_ACTIVITY.getMaxScore()),
                maxRecentChanges
        );
    }

    private int clampFactor(int value, int max) {
        return Math.min(max, Math.max(0, value));
    }

    private String buildRecommendation(RiskLevel level) {
        return switch (level) {
            case HIGH -> "Prioritize manual code review; inspect hotspot, critical-file, and co-change impacts closely.";
            case MEDIUM -> "Standard peer review recommended; verify affected hotspots or configuration changes.";
            case LOW -> "Routine review sufficient; low structural and churn risk signals.";
        };
    }

    private List<String> buildReasons(
            CommitMetadata commit,
            int totalChangedLines,
            int changeSizeScore,
            HotspotScoringDetails hotspotDetails,
            CriticalFileDetails criticalDetails,
            CoChangeDetails coChangeDetails,
            RecentActivityDetails recentDetails
    ) {
        List<String> reasons = new ArrayList<>();

        if (changeSizeScore >= 15) {
            reasons.add(String.format("Large code change detected (%d changed lines across %d file(s); +%d/25).",
                    totalChangedLines, commit.filesChanged(), changeSizeScore));
        } else if (changeSizeScore > 0) {
            reasons.add(String.format("Code change of %d line(s) across %d file(s) (+%d/25).",
                    totalChangedLines, commit.filesChanged(), changeSizeScore));
        }

        if (hotspotDetails.highCount() > 0 || hotspotDetails.mediumCount() > 0) {
            reasons.add(String.format("%d high-hotspot and %d medium-hotspot file(s) modified (+%d/25).",
                    hotspotDetails.highCount(), hotspotDetails.mediumCount(), hotspotDetails.score()));
        }

        if (!criticalDetails.criticalFiles().isEmpty()) {
            reasons.add(String.format("Critical files modified: %s (+%d/20).",
                    String.join(", ", criticalDetails.criticalFiles()), criticalDetails.score()));
        }

        if (coChangeDetails.coupledPairs() > 0) {
            reasons.add(String.format("%d historically related file pair(s) modified together (max Jaccard %.2f; +%d/15).",
                    coChangeDetails.coupledPairs(), coChangeDetails.maxJaccard(), coChangeDetails.score()));
        }

        if (recentDetails.score() > 0) {
            reasons.add(String.format("Repeated recent modification activity on affected files (up to %d recent changes within %dd; +%d/15).",
                    recentDetails.maxRecentChanges(), analysisConfig.getRecentWindowDays(), recentDetails.score()));
        }

        if (reasons.isEmpty()) {
            reasons.add("Minimal change footprint with no hotspot, critical-file, or recent churn triggers (0/100).");
        }

        return List.copyOf(reasons);
    }

    private record HotspotScoringDetails(int score, int highCount, int mediumCount) {
    }

    private record CriticalFileDetails(int score, List<String> criticalFiles) {
    }

    private record CoChangeDetails(int score, int coupledPairs, double maxJaccard) {
    }

    private record RecentActivityDetails(int score, int maxRecentChanges) {
    }
}
