package com.commitguard.risk;

import java.util.List;

/**
 * Explainable review-priority assessment for an analyzed commit.
 */
public record RiskAssessment(
        String commitHash,
        int riskScore,
        RiskLevel riskLevel,
        int changeSizeScore,
        int hotspotInvolvementScore,
        int criticalFilesScore,
        int relatedFilesScore,
        int recentActivityScore,
        List<String> criticalFilesTouched,
        RiskExplanation explanation,
        String recommendation
) {
}
