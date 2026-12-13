package com.commitguard.risk;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Configurable risk-scoring thresholds and critical-file matching patterns.
 */
@Validated
@ConfigurationProperties(prefix = "commitguard.risk")
public class RiskRuleConfig {

    @Min(0)
    @Max(98)
    private int lowMaxScore = 39;

    @Min(1)
    @Max(99)
    private int mediumMaxScore = 69;

    private List<String> criticalFilePatterns = new ArrayList<>(List.of(
            "application.properties",
            "application.yml",
            "application.yaml",
            "pom.xml",
            "build.gradle",
            "build.gradle.kts",
            "*security*",
            "*authconfig*",
            "*authfilter*",
            "*oauth*",
            "*jwt*",
            "db/migration/*",
            "*migration*",
            "*.sql",
            "Dockerfile",
            "docker-compose*.yml"
    ));

    public int getLowMaxScore() {
        return lowMaxScore;
    }

    public void setLowMaxScore(int lowMaxScore) {
        this.lowMaxScore = lowMaxScore;
    }

    public int getMediumMaxScore() {
        return mediumMaxScore;
    }

    public void setMediumMaxScore(int mediumMaxScore) {
        this.mediumMaxScore = mediumMaxScore;
    }

    public List<String> getCriticalFilePatterns() {
        return criticalFilePatterns;
    }

    public void setCriticalFilePatterns(List<String> criticalFilePatterns) {
        this.criticalFilePatterns = criticalFilePatterns != null ? criticalFilePatterns : new ArrayList<>();
    }

    public boolean isCriticalFile(String rawPath) {
        if (rawPath == null || rawPath.isBlank() || criticalFilePatterns == null) {
            return false;
        }
        String normalizedPath = rawPath.replace('\\', '/').toLowerCase(Locale.ROOT);
        int lastSlash = normalizedPath.lastIndexOf('/');
        String fileName = lastSlash >= 0 ? normalizedPath.substring(lastSlash + 1) : normalizedPath;

        for (String rawPattern : criticalFilePatterns) {
            if (rawPattern == null || rawPattern.isBlank()) {
                continue;
            }
            String pattern = rawPattern.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
            if (matchesGlob(normalizedPath, fileName, pattern)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Assigns higher weight to security/auth/database-migration files (10 pts) than
     * general build/configuration files (8 pts) before capping total factor score at 20.
     */
    public int criticalFileWeight(String rawPath) {
        if (!isCriticalFile(rawPath)) {
            return 0;
        }
        String lower = rawPath.replace('\\', '/').toLowerCase(Locale.ROOT);
        if (lower.contains("security")
                || lower.contains("authconfig")
                || lower.contains("authfilter")
                || lower.contains("oauth")
                || lower.contains("jwt")
                || lower.contains("migration")
                || lower.endsWith(".sql")
                || lower.contains("keystore")
                || lower.contains("secret")) {
            return 10;
        }
        return 8;
    }

    private boolean matchesGlob(String normalizedPath, String fileName, String globPattern) {
        String regex = globToRegex(globPattern);
        if (globPattern.contains("/")) {
            // Path patterns like "db/migration/*" match both at repo root and nested under subdirectories.
            return Pattern.matches("(^|.*/)" + regex, normalizedPath);
        }
        return Pattern.matches(regex, fileName);
    }

    private String globToRegex(String glob) {
        StringBuilder sb = new StringBuilder(glob.length() * 2);
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            switch (c) {
                case '*' -> sb.append(".*");
                case '?' -> sb.append('.');
                case '.', '(', ')', '+', '|', '^', '$', '@', '%', '[', ']', '{', '}', '\\' -> {
                    sb.append('\\').append(c);
                }
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
