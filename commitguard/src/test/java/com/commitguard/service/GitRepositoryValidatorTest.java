package com.commitguard.service;

import com.commitguard.config.AnalysisConfig;
import com.commitguard.exception.InvalidRepositoryException;
import com.commitguard.service.GitRepositoryValidator.ValidatedRepository;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitRepositoryValidatorTest {

    @TempDir
    Path tempDir;

    private Path allowedRoot;
    private Path outsideRoot;
    private GitRepositoryValidator validator;

    @BeforeEach
    void setUp() throws Exception {
        allowedRoot = Files.createDirectories(tempDir.resolve("allowed"));
        outsideRoot = Files.createDirectories(tempDir.resolve("outside"));

        AnalysisConfig config = new AnalysisConfig();
        config.setAllowedBasePaths(List.of(allowedRoot.toString()));
        validator = new GitRepositoryValidator(config);
    }

    @Test
    void acceptsValidGitRepositoryInsideAllowedDirectory() throws Exception {
        Path repoDir = Files.createDirectories(allowedRoot.resolve("sample-app"));
        try (Git git = Git.init().setInitialBranch("main").setDirectory(repoDir.toFile()).call()) {
            Files.writeString(repoDir.resolve("README.md"), "# Sample");
            git.add().addFilepattern("README.md").call();
            git.commit().setMessage("Initial commit").setAuthor("Dev", "dev@example.com").call();
        }

        ValidatedRepository result = validator.validate(repoDir.toString());

        assertThat(result.canonicalPath()).isEqualTo(repoDir.toRealPath().toString());
        assertThat(result.directoryName()).isEqualTo("sample-app");
        assertThat(result.defaultBranch()).isEqualTo("main");
    }

    @Test
    void rejectsNonExistentDirectory() {
        Path missing = allowedRoot.resolve("does-not-exist");

        assertThatThrownBy(() -> validator.validate(missing.toString()))
                .isInstanceOf(InvalidRepositoryException.class)
                .hasMessageContaining("does not exist");
    }

    @Test
    void rejectsRegularFileInsteadOfDirectory() throws Exception {
        Path file = Files.writeString(allowedRoot.resolve("not-a-dir.txt"), "hello");

        assertThatThrownBy(() -> validator.validate(file.toString()))
                .isInstanceOf(InvalidRepositoryException.class)
                .hasMessageContaining("not a directory");
    }

    @Test
    void rejectsNonGitDirectoryInsideAllowedRoot() throws Exception {
        Path plainDir = Files.createDirectories(allowedRoot.resolve("plain-folder"));

        assertThatThrownBy(() -> validator.validate(plainDir.toString()))
                .isInstanceOf(InvalidRepositoryException.class)
                .hasMessageContaining("not contain a valid Git repository");
    }

    @Test
    void rejectsSubdirectoryInsideGitRepository() throws Exception {
        Path repoDir = Files.createDirectories(allowedRoot.resolve("parent-repo"));
        try (Git ignored = Git.init().setDirectory(repoDir.toFile()).call()) {
            Path subDir = Files.createDirectories(repoDir.resolve("src"));

            assertThatThrownBy(() -> validator.validate(subDir.toString()))
                    .isInstanceOf(InvalidRepositoryException.class)
                    .hasMessageContaining("not contain a valid Git repository");
        }
    }

    @Test
    void rejectsDirectoryTraversalOutsideAllowedRoot() throws Exception {
        Path outsideRepo = Files.createDirectories(outsideRoot.resolve("secret-repo"));
        try (Git ignored = Git.init().setDirectory(outsideRepo.toFile()).call()) {
            String traversal = allowedRoot.resolve("..").resolve("outside").resolve("secret-repo").toString();

            assertThatThrownBy(() -> validator.validate(traversal))
                    .isInstanceOf(InvalidRepositoryException.class)
                    .hasMessageContaining("outside the allowed base directories");
        }
    }

    @Test
    void rejectsSiblingPrefixCollisionDirectory() throws Exception {
        Path siblingPrefix = Files.createDirectories(tempDir.resolve("allowed-evil"));
        Path evilRepo = Files.createDirectories(siblingPrefix.resolve("repo"));
        try (Git ignored = Git.init().setDirectory(evilRepo.toFile()).call()) {
            assertThatThrownBy(() -> validator.validate(evilRepo.toString()))
                    .isInstanceOf(InvalidRepositoryException.class)
                    .hasMessageContaining("outside the allowed base directories");
        }
    }

    @Test
    void rejectsRegistrationWhenNoAllowedBasePathsConfigured() throws Exception {
        AnalysisConfig emptyConfig = new AnalysisConfig();
        emptyConfig.setAllowedBasePaths(List.of());
        GitRepositoryValidator strictValidator = new GitRepositoryValidator(emptyConfig);

        Path repoDir = Files.createDirectories(allowedRoot.resolve("repo"));
        try (Git ignored = Git.init().setDirectory(repoDir.toFile()).call()) {
            assertThatThrownBy(() -> strictValidator.validate(repoDir.toString()))
                    .isInstanceOf(InvalidRepositoryException.class)
                    .hasMessageContaining("No allowed repository base directories");
        }
    }
}
