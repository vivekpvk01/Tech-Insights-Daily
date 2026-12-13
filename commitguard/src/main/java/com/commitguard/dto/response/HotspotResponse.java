package com.commitguard.dto.response;

import java.time.Instant;

public record HotspotResponse(
        String filePath,
        int changeCount,
        int recentChangeCount,
        int contributorCount,
        int totalInsertions,
        int totalDeletions,
        Instant lastModifiedAt,
        double hotspotScore,
        String hotspotLevel
) {
}
