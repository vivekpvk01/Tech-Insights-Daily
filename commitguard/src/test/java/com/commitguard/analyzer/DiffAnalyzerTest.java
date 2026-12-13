package com.commitguard.analyzer;

import com.commitguard.analyzer.CommitMetadata.ChangeType;
import com.commitguard.analyzer.CommitMetadata.FileChange;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DiffAnalyzerTest {

    @TempDir
    Path tempDir;

    private final DiffAnalyzer diffAnalyzer = new DiffAnalyzer();

    @Test
    void extractsAddedModifiedRenamedDeletedAndBinaryChangesAccurately() throws Exception {
        try (Git git = Git.init().setDirectory(tempDir.toFile()).call()) {
            // 1. Initial commit: 3-line file added
            Files.writeString(tempDir.resolve("Service.java"), "line1\nline2\nline3\n");
            git.add().addFilepattern("Service.java").call();
            RevCommit initial = git.commit().setMessage("Initial commit").setAuthor("Alice", "alice@example.com").call();

            // 2. Modify file (+2 lines, -1 line) + add binary file
            Files.writeString(tempDir.resolve("Service.java"), "line1\nline2_updated\nline3\nline4\n");
            byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x00, 0x01, 0x02, 0x03};
            Files.write(tempDir.resolve("logo.png"), pngBytes);
            git.add().addFilepattern("Service.java").addFilepattern("logo.png").call();
            RevCommit modifyAndBinary = git.commit().setMessage("Modify & binary").setAuthor("Alice", "alice@example.com").call();

            // 3. Rename Service.java -> RenamedService.java
            Files.move(tempDir.resolve("Service.java"), tempDir.resolve("RenamedService.java"));
            git.rm().addFilepattern("Service.java").call();
            git.add().addFilepattern("RenamedService.java").call();
            RevCommit renameCommit = git.commit().setMessage("Rename service").setAuthor("Alice", "alice@example.com").call();

            // 4. Delete RenamedService.java
            git.rm().addFilepattern("RenamedService.java").call();
            RevCommit deleteCommit = git.commit().setMessage("Delete service").setAuthor("Alice", "alice@example.com").call();

            Repository repo = git.getRepository();
            try (RevWalk walk = new RevWalk(repo)) {
                List<FileChange> initialDiff = diffAnalyzer.analyzeCommitDiff(repo, walk, walk.parseCommit(initial.getId()));
                assertThat(initialDiff).hasSize(1);
                assertThat(initialDiff.get(0).filePath()).isEqualTo("Service.java");
                assertThat(initialDiff.get(0).changeType()).isEqualTo(ChangeType.ADDED);
                assertThat(initialDiff.get(0).insertions()).isEqualTo(3);
                assertThat(initialDiff.get(0).deletions()).isZero();
                assertThat(initialDiff.get(0).binary()).isFalse();

                List<FileChange> modDiff = diffAnalyzer.analyzeCommitDiff(repo, walk, walk.parseCommit(modifyAndBinary.getId()));
                assertThat(modDiff).hasSize(2);
                FileChange javaChange = modDiff.stream().filter(c -> c.filePath().equals("Service.java")).findFirst().orElseThrow();
                assertThat(javaChange.changeType()).isEqualTo(ChangeType.MODIFIED);
                assertThat(javaChange.insertions()).isEqualTo(2);
                assertThat(javaChange.deletions()).isEqualTo(1);
                assertThat(javaChange.binary()).isFalse();

                FileChange binChange = modDiff.stream().filter(c -> c.filePath().equals("logo.png")).findFirst().orElseThrow();
                assertThat(binChange.binary()).isTrue();
                assertThat(binChange.insertions()).isZero();
                assertThat(binChange.deletions()).isZero();

                List<FileChange> renameDiff = diffAnalyzer.analyzeCommitDiff(repo, walk, walk.parseCommit(renameCommit.getId()));
                assertThat(renameDiff).hasSize(1);
                assertThat(renameDiff.get(0).changeType()).isEqualTo(ChangeType.RENAMED);
                assertThat(renameDiff.get(0).filePath()).isEqualTo("RenamedService.java");
                assertThat(renameDiff.get(0).oldPath()).isEqualTo("Service.java");

                List<FileChange> deleteDiff = diffAnalyzer.analyzeCommitDiff(repo, walk, walk.parseCommit(deleteCommit.getId()));
                assertThat(deleteDiff).hasSize(1);
                assertThat(deleteDiff.get(0).changeType()).isEqualTo(ChangeType.DELETED);
                assertThat(deleteDiff.get(0).filePath()).isEqualTo("RenamedService.java");
                assertThat(deleteDiff.get(0).deletions()).isEqualTo(4);
                assertThat(deleteDiff.get(0).insertions()).isZero();
            }
        }
    }

    @Test
    void handlesMissingParentCommitGracefullyViaEmptyTreeFallback() throws Exception {
        ObjectId parentId;
        ObjectId childId;
        try (Git git = Git.init().setDirectory(tempDir.toFile()).call()) {
            Files.writeString(tempDir.resolve("Base.java"), "class Base {}\n");
            git.add().addFilepattern("Base.java").call();
            parentId = git.commit().setMessage("Parent").setAuthor("Alice", "alice@example.com").call().getId();

            Files.writeString(tempDir.resolve("Child.java"), "class Child {}\n");
            git.add().addFilepattern("Child.java").call();
            childId = git.commit().setMessage("Child").setAuthor("Alice", "alice@example.com").call().getId();
        }

        // Remove parent commit loose object to simulate a shallow-clone boundary
        String hex = parentId.getName();
        Path parentObj = tempDir.resolve(".git").resolve("objects").resolve(hex.substring(0, 2)).resolve(hex.substring(2));
        parentObj.toFile().setWritable(true);
        Files.delete(parentObj);

        try (Git git = Git.open(tempDir.toFile())) {
            Repository repo = git.getRepository();
            try (RevWalk walk = new RevWalk(repo)) {
                List<FileChange> changes = diffAnalyzer.analyzeCommitDiff(repo, walk, walk.parseCommit(childId));
                assertThat(changes).extracting(FileChange::filePath).contains("Base.java", "Child.java");
            }
        }
    }
}
