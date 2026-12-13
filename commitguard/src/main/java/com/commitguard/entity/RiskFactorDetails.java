package com.commitguard.entity;

import java.util.List;

/**
 * JSONB payload stored inside {@code risk_assessments.factor_details} to keep
 * individual risk factor scores and explanations traceable.
 */
public record RiskFactorDetails(
        int changeSize,
        int hotspotInvolvement,
        int criticalFiles,
        int relatedFiles,
        int recentActivity,
        List<String> criticalFilesTouched,
        List<String> reasons,
        String recommendation
) {
}
