package com.commitguard.dto.response;

public record CoChangeResponse(
        String fileA,
        String fileB,
        int coChangeCount,
        int fileACommitCount,
        int fileBCommitCount,
        int unionCommitCount,
        double jaccardSimilarity
) {
}
