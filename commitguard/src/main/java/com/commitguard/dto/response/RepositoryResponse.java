package com.commitguard.dto.response;

import java.time.Instant;

public record RepositoryResponse(
        Long id,
        String name,
        String localPath,
        String defaultBranch,
        String status,
        String message,
        Instant createdAt,
        Instant lastAnalyzedAt
) {
}
