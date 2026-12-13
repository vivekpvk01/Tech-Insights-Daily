package com.commitguard.risk;

/**
 * Review-priority risk level derived from a 0-100 heuristic score.
 */
public enum RiskLevel {
    LOW,
    MEDIUM,
    HIGH;

    public static final int DEFAULT_LOW_MAX = 39;
    public static final int DEFAULT_MEDIUM_MAX = 69;

    public static RiskLevel fromScore(int score) {
        return fromScore(score, DEFAULT_LOW_MAX, DEFAULT_MEDIUM_MAX);
    }

    public static RiskLevel fromScore(int score, int lowMax, int mediumMax) {
        if (score < 0 || score > 100) {
            throw new IllegalArgumentException("Risk score must be between 0 and 100, got: " + score);
        }
        if (score <= lowMax) {
            return LOW;
        }
        if (score <= mediumMax) {
            return MEDIUM;
        }
        return HIGH;
    }
}
