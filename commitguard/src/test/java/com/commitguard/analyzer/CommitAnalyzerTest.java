package com.commitguard.analyzer;

import com.commitguard.config.AnalysisConfig;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeCommand.FastForwardMode;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CommitAnalyzerTest {

    @TempDir
    Path tempDir;

    private final CommitAnalyzer commitAnalyzer = new CommitAnalyzer(new DiffAnalyzer());

    @Test
    void returnsEmptyListForUnbornRepositoryWithoutThrowing() throws Exception {
        try (Git git = Git.init().setDirectory(tempDir.toFile()).call()) {
            List<CommitMetadata> commits = commitAnalyzer.extractCommits(git.getRepository(), "main", 100, false);
            assertThat(commits).isEmpty();
        }
    }

    @Test
    void extractsCommitsRespectsMaxLimitAndMergeCommitPolicy() throws Exception {
        try (Git git = Git.init().setInitialBranch("main").setDirectory(tempDir.toFile()).call()) {
            PersonIdent alice = new PersonIdent("Alice", "alice@example.com", Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
            Files.writeString(tempDir.resolve("Main.java"), "class Main {}\n");
            git.add().addFilepattern("Main.java").call();
            git.commit().setMessage("feat: initial").setAuthor(alice).setCommitter(alice).call();

            git.checkout().setCreateBranch(true).setName("feature").call();
            PersonIdent bob = new PersonIdent("Bob", "bob@example.com", Instant.parse("2026-01-02T10:00:00Z"), ZoneOffset.UTC);
            Files.writeString(tempDir.resolve("Feature.java"), "class Feature {}\n");
            git.add().addFilepattern("Feature.java").call();
            RevCommit featureCommit = git.commit().setMessage("feat: add feature").setAuthor(bob).setCommitter(bob).call();

            git.checkout().setName("main").call();
            PersonIdent carol = new PersonIdent("Carol", "carol@example.com", Instant.parse("2026-01-03T10:00:00Z"), ZoneOffset.UTC);
            Files.writeString(tempDir.resolve("Docs.md"), "# Docs\n");
            git.add().addFilepattern("Docs.md").call();
            git.commit().setMessage("docs: readme").setAuthor(carol).setCommitter(carol).call();

            git.merge()
                    .include(featureCommit)
                    .setFastForward(FastForwardMode.NO_FF)
                    .setMessage("Merge branch 'feature'")
                    .call();

            // Exclude merge commits (policy default) -> 3 non-merge commits, deduplicated
            List<CommitMetadata> withoutMerges = commitAnalyzer.extractCommits(git.getRepository(), "main", 100, false);
            assertThat(withoutMerges).hasSize(3);
            assertThat(withoutMerges).noneMatch(CommitMetadata::mergeCommit);
            assertThat(withoutMerges.stream().map(CommitMetadata::commitHash).distinct().count()).isEqualTo(3);

            // Include merge commits -> 4 commits
            List<CommitMetadata> withMerges = commitAnalyzer.extractCommits(git.getRepository(), "main", 100, true);
            assertThat(withMerges).hasSize(4);
            assertThat(withMerges.stream().filter(CommitMetadata::mergeCommit).count()).isEqualTo(1);

            // Respect maxCommits cap
            List<CommitMetadata> capped = commitAnalyzer.extractCommits(git.getRepository(), "main", 2, false);
            assertThat(capped).hasSize(2);
        }
    }

    @Test
    void gitRepositoryAnalyzerReadsSnapshotEndToEnd() throws Exception {
        try (Git git = Git.init().setInitialBranch("main").setDirectory(tempDir.toFile()).call()) {
            Files.writeString(tempDir.resolve("App.java"), "public class App {}\n");
            git.add().addFilepattern("App.java").call();
            git.commit().setMessage("Initial commit").setAuthor("Dev", "dev@example.com").call();
        }

        AnalysisConfig config = new AnalysisConfig();
        GitRepositoryAnalyzer analyzer = new GitRepositoryAnalyzer(commitAnalyzer, config);
        GitRepositoryAnalyzer.RepositorySnapshot snapshot = analyzer.analyzeRepository(tempDir, null);

        assertThat(snapshot.branch()).isEqualTo("main");
        assertThat(snapshot.commits()).hasSize(1);
        assertThat(snapshot.commits().get(0).authorName()).isEqualTo("Dev");
        assertThat(snapshot.commits().get(0).insertions()).isEqualTo(1);
    }
}
