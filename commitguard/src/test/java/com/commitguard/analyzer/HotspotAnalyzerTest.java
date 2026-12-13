package com.commitguard.analyzer;

import com.commitguard.analyzer.CommitMetadata.ChangeType;
import com.commitguard.analyzer.CommitMetadata.FileChange;
import com.commitguard.analyzer.HotspotResult.HotspotLevel;
import com.commitguard.config.AnalysisConfig;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HotspotAnalyzerTest {

    @Test
    void calculatesWeightedHotspotScoresExcludesVendorDirsAndKeepsDeletedHistory() {
        AnalysisConfig config = new AnalysisConfig();
        config.setRecentWindowDays(30);
        HotspotAnalyzer analyzer = new HotspotAnalyzer(config);

        Instant now = Instant.parse("2026-06-01T12:00:00Z");
        Instant recent = now.minus(5, ChronoUnit.DAYS);
        Instant old = now.minus(60, ChronoUnit.DAYS);

        List<CommitMetadata> commits = new ArrayList<>();
        // AuthService.java: 4 changes (4 recent), 2 contributors -> F=100, R=100, C=100 -> H=100 (HIGH)
        commits.add(commit("c1", "Alice", "alice@example.com", recent, "src/AuthService.java", ChangeType.ADDED, 20, 0));
        commits.add(commit("c2", "Bob", "bob@example.com", recent, "src/AuthService.java", ChangeType.MODIFIED, 10, 5));
        commits.add(commit("c3", "Alice", "alice@example.com", recent, "src/AuthService.java", ChangeType.MODIFIED, 5, 2));
        commits.add(commit("c4", "Bob", "bob@example.com", recent, "src/AuthService.java", ChangeType.MODIFIED, 3, 1));

        // UserController.java: 2 changes (2 recent), 1 contributor -> F=50, R=50, C=50 -> H=50 (MEDIUM)
        commits.add(commit("c5", "Alice", "alice@example.com", recent, "src/UserController.java", ChangeType.ADDED, 15, 0));
        commits.add(commit("c6", "Alice", "alice@example.com", recent, "src/UserController.java", ChangeType.MODIFIED, 4, 2));

        // LegacyHelper.java: 1 old change, 1 contributor, later deleted -> F=25, R=0, C=50 -> H=22.5 (LOW), retained!
        commits.add(commit("c7", "Alice", "alice@example.com", old, "src/LegacyHelper.java", ChangeType.DELETED, 0, 30));

        // Vendor/generated file -> excluded completely
        commits.add(commit("c8", "Alice", "alice@example.com", recent, "node_modules/lib/index.js", ChangeType.ADDED, 500, 0));
        commits.add(commit("c9", "Alice", "alice@example.com", recent, "target/classes/App.class", ChangeType.ADDED, 10, 0));

        List<HotspotResult> results = analyzer.analyze(commits, now);

        assertThat(results).extracting(HotspotResult::filePath)
                .containsExactly("src/AuthService.java", "src/UserController.java", "src/LegacyHelper.java");

        HotspotResult auth = results.get(0);
        assertThat(auth.hotspotScore()).isCloseTo(100.0, within(0.01));
        assertThat(auth.hotspotLevel()).isEqualTo(HotspotLevel.HIGH);
        assertThat(auth.contributorCount()).isEqualTo(2);

        HotspotResult controller = results.get(1);
        assertThat(controller.hotspotScore()).isCloseTo(50.0, within(0.01));
        assertThat(controller.hotspotLevel()).isEqualTo(HotspotLevel.MEDIUM);

        HotspotResult legacy = results.get(2);
        assertThat(legacy.hotspotScore()).isCloseTo(22.5, within(0.01));
        assertThat(legacy.hotspotLevel()).isEqualTo(HotspotLevel.LOW);
        assertThat(legacy.deletedInLatest()).isTrue();
    }

    private CommitMetadata commit(
            String hash, String author, String email, Instant when,
            String path, ChangeType type, int ins, int del
    ) {
        return new CommitMetadata(
                hash, author, email, "msg", when, List.of(), false, 1, ins, del,
                List.of(new FileChange(path, null, type, ins, del, false))
        );
    }
}
