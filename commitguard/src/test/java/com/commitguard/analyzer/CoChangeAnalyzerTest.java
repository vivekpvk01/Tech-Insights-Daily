package com.commitguard.analyzer;

import com.commitguard.analyzer.CommitMetadata.ChangeType;
import com.commitguard.analyzer.CommitMetadata.FileChange;
import com.commitguard.config.AnalysisConfig;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CoChangeAnalyzerTest {

    @Test
    void computesJaccardSimilarityAndAppliesSupportAndBulkGuards() {
        AnalysisConfig config = new AnalysisConfig();
        config.setCoChangeMinFileCommits(2);
        config.setCoChangeMinSupport(2);
        config.setCoChangeMinJaccard(0.25);
        config.setCoChangeMaxFilesPerCommit(4);
        config.setCoChangeMaxResults(10);

        CoChangeAnalyzer analyzer = new CoChangeAnalyzer(config);
        Instant t = Instant.parse("2026-06-01T10:00:00Z");

        List<CommitMetadata> commits = List.of(
                // AuthController & AuthService together in 3 commits; AuthController total=4, AuthService total=4 -> union=5, J=3/5=0.6
                multiCommit("c1", t, "src/AuthController.java", "src/AuthService.java"),
                multiCommit("c2", t, "src/AuthController.java", "src/AuthService.java"),
                multiCommit("c3", t, "src/AuthController.java", "src/AuthService.java"),
                multiCommit("c4", t, "src/AuthController.java", "src/Other.java"),
                multiCommit("c5", t, "src/AuthService.java", "src/Extra.java"),
                // Bulk commit > maxFilesPerCommit (4) -> skipped
                multiCommit("c6", t, "a.java", "b.java", "c.java", "d.java", "e.java"),
                // Vendor path excluded
                multiCommit("c7", t, "node_modules/a.js", "node_modules/b.js"),
                multiCommit("c8", t, "node_modules/a.js", "node_modules/b.js")
        );

        CoChangeResult result = analyzer.analyze(commits);

        assertThat(result.skippedBulkCommits()).isEqualTo(1);
        assertThat(result.relationships()).hasSize(1);
        FileRelationship rel = result.relationships().get(0);
        assertThat(rel.fileA()).isEqualTo("src/AuthController.java");
        assertThat(rel.fileB()).isEqualTo("src/AuthService.java");
        assertThat(rel.coChangeCount()).isEqualTo(3);
        assertThat(rel.unionCommitCount()).isEqualTo(5);
        assertThat(rel.jaccardSimilarity()).isCloseTo(0.6, within(0.0001));
    }

    @Test
    void enforcesMaxResultsLimit() {
        AnalysisConfig config = new AnalysisConfig();
        config.setCoChangeMinFileCommits(2);
        config.setCoChangeMinSupport(2);
        config.setCoChangeMinJaccard(0.5);
        config.setCoChangeMaxResults(2);
        CoChangeAnalyzer analyzer = new CoChangeAnalyzer(config);

        Instant t = Instant.now();
        List<CommitMetadata> commits = new ArrayList<>();
        commits.add(multiCommit("c1", t, "A.java", "B.java", "C.java", "D.java"));
        commits.add(multiCommit("c2", t, "A.java", "B.java", "C.java", "D.java"));

        CoChangeResult result = analyzer.analyze(commits);
        assertThat(result.relationships()).hasSize(2);
    }

    private CommitMetadata multiCommit(String hash, Instant when, String... paths) {
        List<FileChange> changes = new ArrayList<>();
        for (String p : paths) {
            changes.add(new FileChange(p, null, ChangeType.MODIFIED, 5, 2, false));
        }
        return new CommitMetadata(hash, "Alice", "alice@example.com", "msg", when, List.of(), false,
                paths.length, paths.length * 5, paths.length * 2, changes);
    }
}
