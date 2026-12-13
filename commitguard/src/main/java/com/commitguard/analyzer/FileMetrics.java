package com.commitguard.analyzer;

import java.time.Instant;

/**
 * Raw aggregated modification statistics for a single file across analyzed commits.
 */
public record FileMetrics(
        String filePath,
        int changeCount,
        int recentChangeCount,
        int contributorCount,
        int totalInsertions,
        int totalDeletions,
        Instant lastModifiedAt,
        boolean deletedInLatest
) {
}
