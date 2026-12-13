package com.commitguard.analyzer;

import java.time.Instant;

/**
 * Calculated file hotspot metrics and normalized classification.
 */
public record HotspotResult(
        String filePath,
        int changeCount,
        int recentChangeCount,
        int contributorCount,
        int totalInsertions,
        int totalDeletions,
        Instant lastModifiedAt,
        double hotspotScore,
        HotspotLevel hotspotLevel,
        boolean deletedInLatest
) {

    public enum HotspotLevel {
        LOW,
        MEDIUM,
        HIGH;

        public static HotspotLevel fromScore(double score) {
            if (score >= 70.0) {
                return HIGH;
            }
            if (score >= 40.0) {
                return MEDIUM;
            }
            return LOW;
        }
    }
}
