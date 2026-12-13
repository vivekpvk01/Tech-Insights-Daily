package com.commitguard.analyzer;

import com.commitguard.analyzer.CommitMetadata.FileChange;
import com.commitguard.config.AnalysisConfig;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Detects historical co-change coupling between files using Jaccard similarity:
 * {@code J(A, B) = |A ∩ B| / |A ∪ B|}.
 * <p>
 * Applies configurable minimum file frequency, minimum co-change support, bulk-commit
 * skipping, and minimum similarity thresholds to avoid noise and combinatorial explosion.
 */
@Component
public class CoChangeAnalyzer {

    private final AnalysisConfig analysisConfig;

    public CoChangeAnalyzer(AnalysisConfig analysisConfig) {
        this.analysisConfig = analysisConfig;
    }

    public CoChangeResult analyze(List<CommitMetadata> commits) {
        if (commits == null || commits.isEmpty()) {
            return new CoChangeResult(List.of(), 0, 0, 0);
        }

        int minFileCommits = analysisConfig.getCoChangeMinFileCommits();
        int minSupport = analysisConfig.getCoChangeMinSupport();
        double minJaccard = analysisConfig.getCoChangeMinJaccard();
        int maxFilesPerCommit = analysisConfig.getCoChangeMaxFilesPerCommit();
        int maxResults = analysisConfig.getCoChangeMaxResults();

        Map<String, Integer> fileCommitCounts = new HashMap<>();
        List<List<String>> eligibleCommitFiles = new ArrayList<>();
        int skippedBulkCommits = 0;

        for (CommitMetadata commit : commits) {
            Set<String> uniqueFiles = new HashSet<>();
            for (FileChange change : commit.fileChanges()) {
                String path = change.filePath();
                if (path != null && !path.isBlank() && !analysisConfig.isExcludedPath(path)) {
                    uniqueFiles.add(path);
                }
            }

            if (uniqueFiles.size() < 2) {
                // Still count single-file commits toward denominator |A ∪ B|
                for (String file : uniqueFiles) {
                    fileCommitCounts.merge(file, 1, Integer::sum);
                }
                continue;
            }

            if (uniqueFiles.size() > maxFilesPerCommit) {
                skippedBulkCommits++;
                continue;
            }

            for (String file : uniqueFiles) {
                fileCommitCounts.merge(file, 1, Integer::sum);
            }
            List<String> sorted = new ArrayList<>(uniqueFiles);
            Collections.sort(sorted);
            eligibleCommitFiles.add(sorted);
        }

        Map<FilePair, Integer> pairCoChangeCounts = new HashMap<>();
        for (List<String> files : eligibleCommitFiles) {
            List<String> frequentFiles = files.stream()
                    .filter(f -> fileCommitCounts.getOrDefault(f, 0) >= minFileCommits)
                    .toList();

            int size = frequentFiles.size();
            for (int i = 0; i < size; i++) {
                String fileA = frequentFiles.get(i);
                for (int j = i + 1; j < size; j++) {
                    String fileB = frequentFiles.get(j);
                    pairCoChangeCounts.merge(new FilePair(fileA, fileB), 1, Integer::sum);
                }
            }
        }

        List<FileRelationship> relationships = new ArrayList<>();
        for (Map.Entry<FilePair, Integer> entry : pairCoChangeCounts.entrySet()) {
            int coCount = entry.getValue();
            if (coCount < minSupport) {
                continue;
            }

            FilePair pair = entry.getKey();
            int countA = fileCommitCounts.getOrDefault(pair.fileA(), 0);
            int countB = fileCommitCounts.getOrDefault(pair.fileB(), 0);
            int union = countA + countB - coCount;
            if (union <= 0) {
                continue;
            }

            double jaccard = roundToFourDecimals((double) coCount / union);
            if (jaccard < minJaccard) {
                continue;
            }

            relationships.add(new FileRelationship(
                    pair.fileA(),
                    pair.fileB(),
                    coCount,
                    countA,
                    countB,
                    union,
                    jaccard
            ));
        }

        relationships.sort(Comparator.comparingDouble(FileRelationship::jaccardSimilarity)
                .thenComparingInt(FileRelationship::coChangeCount)
                .reversed()
                .thenComparing(FileRelationship::fileA)
                .thenComparing(FileRelationship::fileB));

        List<FileRelationship> bounded = relationships.size() > maxResults
                ? List.copyOf(relationships.subList(0, maxResults))
                : List.copyOf(relationships);

        return new CoChangeResult(
                bounded,
                pairCoChangeCounts.size(),
                commits.size(),
                skippedBulkCommits
        );
    }

    private double roundToFourDecimals(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private record FilePair(String fileA, String fileB) {
    }
}
