package com.commitguard.analyzer;

import java.time.Instant;
import java.util.List;

/**
 * Normalized commit record extracted from Git history along with file-level diff changes.
 */
public record CommitMetadata(
        String commitHash,
        String authorName,
        String authorEmail,
        String message,
        Instant committedAt,
        List<String> parentHashes,
        boolean mergeCommit,
        int filesChanged,
        int insertions,
        int deletions,
        List<FileChange> fileChanges
) {

    public int totalChangedLines() {
        return insertions + deletions;
    }

    public enum ChangeType {
        ADDED,
        MODIFIED,
        DELETED,
        RENAMED,
        COPIED
    }

    public record FileChange(
            String filePath,
            String oldPath,
            ChangeType changeType,
            int insertions,
            int deletions,
            boolean binary
    ) {
        public int totalLinesChanged() {
            return insertions + deletions;
        }
    }
}
