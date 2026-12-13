package com.commitguard.report;

import com.commitguard.dto.response.CoChangeResponse;
import com.commitguard.dto.response.HotspotResponse;
import com.commitguard.dto.response.RiskAssessmentResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ReportDTO(
        RepositorySummary summary,
        Instant generatedAt,
        String disclaimer,
        List<HotspotResponse> topHotspots,
        List<RiskAssessmentResponse> highRiskCommits,
        Map<String, Integer> riskDistribution,
        List<String> criticalFilesModified,
        List<CoChangeResponse> coChangeRelationships,
        List<String> reviewRecommendations
) {
}
