package com.commitguard.risk;

import java.util.List;
import java.util.Map;

/**
 * Human-readable explanation accompanying a commit's heuristic risk score.
 */
public record RiskExplanation(
        String summary,
        List<String> reasons,
        Map<String, Integer> factorBreakdown,
        String recommendation
) {
}
