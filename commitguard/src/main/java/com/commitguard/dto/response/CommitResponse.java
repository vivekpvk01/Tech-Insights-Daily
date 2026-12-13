package com.commitguard.dto.response;

import java.time.Instant;
import java.util.List;

public record CommitResponse(
        String commitHash,
        String author,
        String authorEmail,
        String message,
        Instant committedAt,
        int filesChanged,
        int insertions,
        int deletions,
        List<CommitFileResponse> files
) {
    public record CommitFileResponse(
            String filePath,
            String changeType,
            int insertions,
            int deletions
    ) {
    }
}
