package com.commitguard.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration properties governing repository access boundaries, commit traversal limits,
 * hotspot windows, and co-change analysis thresholds.
 */
@Validated
@ConfigurationProperties(prefix = "commitguard.analysis")
public class AnalysisConfig {

    private List<String> allowedBasePaths = new ArrayList<>();

    @Min(1)
    private int maxCommits = 1000;

    @Min(1)
    private int recentWindowDays = 30;

    private boolean includeMergeCommits = false;

    private List<String> excludedPathPrefixes = new ArrayList<>(List.of(
            "node_modules/", "target/", "build/", "dist/", ".git/", "vendor/",
            ".idea/", ".gradle/", "out/", "coverage/"
    ));

    @Min(1)
    private int coChangeMinSupport = 2;

    @Min(1)
    private int coChangeMinFileCommits = 2;

    @DecimalMin("0.0")
    @DecimalMax("1.0")
    private double coChangeMinJaccard = 0.25;

    @Min(2)
    private int coChangeMaxFilesPerCommit = 50;

    @Min(1)
    private int coChangeMaxResults = 50;

    public List<String> getAllowedBasePaths() {
        return allowedBasePaths;
    }

    public void setAllowedBasePaths(List<String> allowedBasePaths) {
        this.allowedBasePaths = allowedBasePaths != null ? allowedBasePaths : new ArrayList<>();
    }

    public int getMaxCommits() {
        return maxCommits;
    }

    public void setMaxCommits(int maxCommits) {
        this.maxCommits = maxCommits;
    }

    public int getRecentWindowDays() {
        return recentWindowDays;
    }

    public void setRecentWindowDays(int recentWindowDays) {
        this.recentWindowDays = recentWindowDays;
    }

    public boolean isIncludeMergeCommits() {
        return includeMergeCommits;
    }

    public void setIncludeMergeCommits(boolean includeMergeCommits) {
        this.includeMergeCommits = includeMergeCommits;
    }

    public List<String> getExcludedPathPrefixes() {
        return excludedPathPrefixes;
    }

    public void setExcludedPathPrefixes(List<String> excludedPathPrefixes) {
        this.excludedPathPrefixes = excludedPathPrefixes != null ? excludedPathPrefixes : new ArrayList<>();
    }

    public int getCoChangeMinSupport() {
        return coChangeMinSupport;
    }

    public void setCoChangeMinSupport(int coChangeMinSupport) {
        this.coChangeMinSupport = coChangeMinSupport;
    }

    public int getCoChangeMinFileCommits() {
        return coChangeMinFileCommits;
    }

    public void setCoChangeMinFileCommits(int coChangeMinFileCommits) {
        this.coChangeMinFileCommits = coChangeMinFileCommits;
    }

    public double getCoChangeMinJaccard() {
        return coChangeMinJaccard;
    }

    public void setCoChangeMinJaccard(double coChangeMinJaccard) {
        this.coChangeMinJaccard = coChangeMinJaccard;
    }

    public int getCoChangeMaxFilesPerCommit() {
        return coChangeMaxFilesPerCommit;
    }

    public void setCoChangeMaxFilesPerCommit(int coChangeMaxFilesPerCommit) {
        this.coChangeMaxFilesPerCommit = coChangeMaxFilesPerCommit;
    }

    public int getCoChangeMaxResults() {
        return coChangeMaxResults;
    }

    public void setCoChangeMaxResults(int coChangeMaxResults) {
        this.coChangeMaxResults = coChangeMaxResults;
    }

    /**
     * Checks whether a repository-relative path falls inside an excluded generated or vendor directory.
     */
    public boolean isExcludedPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank() || excludedPathPrefixes == null) {
            return false;
        }
        String normalized = rawPath.replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
        for (String prefix : excludedPathPrefixes) {
            if (prefix == null || prefix.isBlank()) {
                continue;
            }
            String cleanPrefix = prefix.replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
            if (!cleanPrefix.endsWith("/")) {
                cleanPrefix = cleanPrefix + "/";
            }
            if (normalized.startsWith(cleanPrefix) || normalized.contains("/" + cleanPrefix)) {
                return true;
            }
        }
        return false;
    }
}
