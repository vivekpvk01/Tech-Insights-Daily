package com.commitguard.risk;

/**
 * The five bounded heuristic factors contributing to a commit's review-priority score.
 */
public enum RiskFactor {
    CHANGE_SIZE(25, "Change size", "changeSize"),
    HOTSPOT_INVOLVEMENT(25, "Hotspot involvement", "hotspotInvolvement"),
    CRITICAL_FILES(20, "Critical file modifications", "criticalFiles"),
    RELATED_FILES(15, "Related file changes", "relatedFiles"),
    RECENT_ACTIVITY(15, "Recent modification frequency", "recentActivity");

    private final int maxScore;
    private final String displayName;
    private final String jsonKey;

    RiskFactor(int maxScore, String displayName, String jsonKey) {
        this.maxScore = maxScore;
        this.displayName = displayName;
        this.jsonKey = jsonKey;
    }

    public int getMaxScore() {
        return maxScore;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getJsonKey() {
        return jsonKey;
    }
}
