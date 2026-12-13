package com.commitguard.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record RiskAssessmentResponse(
        String commitHash,
        String author,
        String message,
        Instant committedAt,
        int riskScore,
        String riskLevel,
        Map<String, Integer> factors,
        List<String> criticalFilesTouched,
        List<String> reasons,
        String recommendation
) {
}
