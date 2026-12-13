package com.commitguard.service;

import com.commitguard.config.AnalysisConfig;
import com.commitguard.exception.InvalidRepositoryException;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Repository;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Validates that user-supplied repository paths reside within configured allow-listed
 * directories and point to readable, valid Git repositories.
 */
@Component
public class GitRepositoryValidator {

    private final AnalysisConfig analysisConfig;

    public GitRepositoryValidator(AnalysisConfig analysisConfig) {
        this.analysisConfig = analysisConfig;
    }

    public ValidatedRepository validate(String rawLocalPath) {
        if (rawLocalPath == null || rawLocalPath.isBlank()) {
            throw new InvalidRepositoryException("Repository local path must not be blank.");
        }
        if (rawLocalPath.indexOf('\0') >= 0) {
            throw new InvalidRepositoryException("Repository path contains invalid characters.");
        }

        List<Path> allowedRoots = resolveAllowedRoots();
        if (allowedRoots.isEmpty()) {
            throw new InvalidRepositoryException(
                    "No allowed repository base directories are configured. "
                            + "Set commitguard.analysis.allowed-base-paths before registering repositories.");
        }

        Path requestedPath;
        try {
            requestedPath = Path.of(rawLocalPath.trim());
        } catch (InvalidPathException ex) {
            throw new InvalidRepositoryException("Malformed repository path: " + rawLocalPath, ex);
        }

        if (!Files.exists(requestedPath)) {
            throw new InvalidRepositoryException("Repository directory does not exist: " + rawLocalPath);
        }
        if (!Files.isDirectory(requestedPath)) {
            throw new InvalidRepositoryException("Repository path is not a directory: " + rawLocalPath);
        }
        if (!Files.isReadable(requestedPath)) {
            throw new InvalidRepositoryException("Repository directory is not readable: " + rawLocalPath);
        }

        Path canonicalPath;
        try {
            canonicalPath = requestedPath.toRealPath();
        } catch (IOException ex) {
            throw new InvalidRepositoryException("Unable to resolve canonical path for: " + rawLocalPath, ex);
        }

        boolean withinAllowedRoot = allowedRoots.stream().anyMatch(canonicalPath::startsWith);
        if (!withinAllowedRoot) {
            throw new InvalidRepositoryException(
                    "Repository path is outside the allowed base directories: " + canonicalPath);
        }

        if (!looksLikeGitRoot(canonicalPath)) {
            throw new InvalidRepositoryException(
                    "Directory does not contain a valid Git repository (.git metadata missing): " + canonicalPath);
        }

        String defaultBranch = inspectWithJGit(canonicalPath);
        String directoryName = canonicalPath.getFileName() != null
                ? canonicalPath.getFileName().toString()
                : canonicalPath.toString();

        return new ValidatedRepository(canonicalPath.toString(), directoryName, defaultBranch);
    }

    private List<Path> resolveAllowedRoots() {
        List<String> configured = analysisConfig.getAllowedBasePaths();
        if (configured == null || configured.isEmpty()) {
            return List.of();
        }
        return configured.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(this::toCanonicalOrNormalizedRoot)
                .filter(Objects::nonNull)
                .toList();
    }

    private Path toCanonicalOrNormalizedRoot(String rawRoot) {
        try {
            Path path = Path.of(rawRoot);
            if (Files.exists(path) && Files.isDirectory(path)) {
                return path.toRealPath();
            }
            return path.toAbsolutePath().normalize();
        } catch (InvalidPathException | IOException ex) {
            return null;
        }
    }

    private boolean looksLikeGitRoot(Path dir) {
        if (Files.exists(dir.resolve(".git"))) {
            return true;
        }
        // Also allow bare Git repositories
        return Files.isRegularFile(dir.resolve("HEAD")) && Files.isDirectory(dir.resolve("objects"));
    }

    private String inspectWithJGit(Path canonicalPath) {
        try (Git git = Git.open(canonicalPath.toFile())) {
            Repository repository = git.getRepository();
            if (!repository.getObjectDatabase().exists()) {
                throw new InvalidRepositoryException(
                        "Git object database does not exist in directory: " + canonicalPath);
            }
            String branch = repository.getBranch();
            return (branch != null && !branch.isBlank()) ? branch : "HEAD";
        } catch (InvalidRepositoryException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new InvalidRepositoryException(
                    "Failed to open valid Git repository at: " + canonicalPath, ex);
        }
    }

    public record ValidatedRepository(
            String canonicalPath,
            String directoryName,
            String defaultBranch
    ) {
    }
}
