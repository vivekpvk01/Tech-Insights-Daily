package com.commitguard.analyzer;

import java.util.List;

/**
 * Summary output of co-change analysis across analyzed commits.
 */
public record CoChangeResult(
        List<FileRelationship> relationships,
        int totalPairsEvaluated,
        int commitsAnalyzed,
        int skippedBulkCommits
) {
}
