package com.commitguard.dto.response;

import java.time.Instant;

public record AnalysisRunResponse(
        Long repositoryId,
        Long analysisRunId,
        String status,
        int commitsAnalyzed,
        int hotspotsDetected,
        int highRiskCommits,
        Instant startedAt,
        Instant completedAt,
        String errorMessage
) {
}
