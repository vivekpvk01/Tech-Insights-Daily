package com.commitguard.analyzer;

/**
 * Historical co-change relationship between two repository files measured by Jaccard similarity.
 */
public record FileRelationship(
        String fileA,
        String fileB,
        int coChangeCount,
        int fileACommitCount,
        int fileBCommitCount,
        int unionCommitCount,
        double jaccardSimilarity
) {
    public boolean involves(String path) {
        return fileA.equals(path) || fileB.equals(path);
    }
}
