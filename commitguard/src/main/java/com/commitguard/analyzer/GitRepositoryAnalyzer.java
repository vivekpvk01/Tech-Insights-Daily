package com.commitguard.analyzer;

import com.commitguard.config.AnalysisConfig;
import com.commitguard.exception.AnalysisExecutionException;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Repository;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Entry point for reading commit and diff history from a validated local Git repository.
 */
@Component
public class GitRepositoryAnalyzer {

    private final CommitAnalyzer commitAnalyzer;
    private final AnalysisConfig analysisConfig;

    public GitRepositoryAnalyzer(CommitAnalyzer commitAnalyzer, AnalysisConfig analysisConfig) {
        this.commitAnalyzer = commitAnalyzer;
        this.analysisConfig = analysisConfig;
    }

    public RepositorySnapshot analyzeRepository(Path repositoryPath, String targetBranch) {
        try (Git git = Git.open(repositoryPath.toFile())) {
            Repository repository = git.getRepository();
            String resolvedBranch = (targetBranch != null && !targetBranch.isBlank())
                    ? targetBranch
                    : safeBranchName(repository);

            List<CommitMetadata> commits = commitAnalyzer.extractCommits(
                    repository,
                    resolvedBranch,
                    analysisConfig.getMaxCommits(),
                    analysisConfig.isIncludeMergeCommits()
            );
            return new RepositorySnapshot(resolvedBranch, commits);
        } catch (IOException ex) {
            throw new AnalysisExecutionException(
                    "Failed to read Git repository history at: " + repositoryPath, ex);
        }
    }

    private String safeBranchName(Repository repository) throws IOException {
        String branch = repository.getBranch();
        return (branch != null && !branch.isBlank()) ? branch : "HEAD";
    }

    public record RepositorySnapshot(
            String branch,
            List<CommitMetadata> commits
    ) {
    }
}
