package com.commitguard.analyzer;

import com.commitguard.analyzer.CommitMetadata.FileChange;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevSort;
import org.eclipse.jgit.revwalk.RevWalk;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Traverses commit history on a Git branch using {@link RevWalk}, enforcing commit limits,
 * deduplicating hashes, and applying the documented merge-commit policy.
 */
@Component
public class CommitAnalyzer {

    private final DiffAnalyzer diffAnalyzer;

    public CommitAnalyzer(DiffAnalyzer diffAnalyzer) {
        this.diffAnalyzer = diffAnalyzer;
    }

    public List<CommitMetadata> extractCommits(
            Repository repository,
            String branchName,
            int maxCommits,
            boolean includeMergeCommits
    ) throws IOException {
        ObjectId startId = resolveStartObjectId(repository, branchName);
        if (startId == null) {
            // Empty / unborn repository with no commits yet.
            return List.of();
        }

        List<CommitMetadata> commits = new ArrayList<>();
        Set<String> visitedHashes = new HashSet<>();

        try (RevWalk revWalk = new RevWalk(repository)) {
            revWalk.sort(RevSort.COMMIT_TIME_DESC);
            revWalk.markStart(revWalk.parseCommit(startId));

            for (RevCommit commit : revWalk) {
                if (commits.size() >= maxCommits) {
                    break;
                }

                String hash = commit.getName();
                if (!visitedHashes.add(hash)) {
                    continue;
                }

                boolean isMerge = commit.getParentCount() > 1;
                if (isMerge && !includeMergeCommits) {
                    continue;
                }

                PersonIdent author = commit.getAuthorIdent();
                String authorName = (author != null && author.getName() != null && !author.getName().isBlank())
                        ? author.getName()
                        : "Unknown";
                String authorEmail = (author != null && author.getEmailAddress() != null)
                        ? author.getEmailAddress()
                        : "";

                Instant committedAt = Instant.ofEpochSecond(commit.getCommitTime());
                List<String> parentHashes = new ArrayList<>(commit.getParentCount());
                for (RevCommit parent : commit.getParents()) {
                    parentHashes.add(parent.getName());
                }

                List<FileChange> fileChanges = diffAnalyzer.analyzeCommitDiff(repository, revWalk, commit);
                int totalInsertions = fileChanges.stream().mapToInt(FileChange::insertions).sum();
                int totalDeletions = fileChanges.stream().mapToInt(FileChange::deletions).sum();

                String message = commit.getFullMessage() != null ? commit.getFullMessage().trim() : "";

                commits.add(new CommitMetadata(
                        hash,
                        authorName,
                        authorEmail,
                        message,
                        committedAt,
                        List.copyOf(parentHashes),
                        isMerge,
                        fileChanges.size(),
                        totalInsertions,
                        totalDeletions,
                        List.copyOf(fileChanges)
                ));
            }
        }

        return commits;
    }

    private ObjectId resolveStartObjectId(Repository repository, String branchName) throws IOException {
        if (branchName != null && !branchName.isBlank()) {
            ObjectId branchId = repository.resolve(branchName);
            if (branchId != null) {
                return branchId;
            }
        }
        return repository.resolve(Constants.HEAD);
    }
}
