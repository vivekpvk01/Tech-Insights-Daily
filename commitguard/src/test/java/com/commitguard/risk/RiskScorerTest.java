package com.commitguard.risk;

import com.commitguard.analyzer.CommitMetadata;
import com.commitguard.analyzer.CommitMetadata.ChangeType;
import com.commitguard.analyzer.CommitMetadata.FileChange;
import com.commitguard.analyzer.FileRelationship;
import com.commitguard.analyzer.HotspotResult;
import com.commitguard.analyzer.HotspotResult.HotspotLevel;
import com.commitguard.config.AnalysisConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RiskScorerTest {

    private RiskScorer riskScorer;

    @BeforeEach
    void setUp() {
        riskScorer = new RiskScorer(new RiskRuleConfig(), new AnalysisConfig());
    }

    @ParameterizedTest
    @CsvSource({
            "0, LOW",
            "39, LOW",
            "40, MEDIUM",
            "69, MEDIUM",
            "70, HIGH",
            "100, HIGH"
    })
    void classifiesBoundaryRiskScoresCorrectly(int score, RiskLevel expected) {
        assertThat(RiskLevel.fromScore(score)).isEqualTo(expected);
    }

    @Test
    void rejectsOutOfRangeScoresAndClampsComputedScoresSafely() {
        assertThatThrownBy(() -> RiskLevel.fromScore(-1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RiskLevel.fromScore(101))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(riskScorer.clampScore(-10)).isZero();
        assertThat(riskScorer.clampScore(150)).isEqualTo(100);
    }

    @Test
    void scoresChangeSizeBracketsDeterministically() {
        assertThat(riskScorer.scoreChangeSize(0)).isZero();
        assertThat(riskScorer.scoreChangeSize(49)).isEqualTo(2);
        assertThat(riskScorer.scoreChangeSize(50)).isEqualTo(8);
        assertThat(riskScorer.scoreChangeSize(200)).isEqualTo(8);
        assertThat(riskScorer.scoreChangeSize(201)).isEqualTo(15);
        assertThat(riskScorer.scoreChangeSize(500)).isEqualTo(15);
        assertThat(riskScorer.scoreChangeSize(501)).isEqualTo(20);
        assertThat(riskScorer.scoreChangeSize(1000)).isEqualTo(20);
        assertThat(riskScorer.scoreChangeSize(1001)).isEqualTo(25);
    }

    @Test
    void computesBoundedExplainableHighRiskScoreAcrossAllFiveFactors() {
        Instant now = Instant.parse("2026-06-01T12:00:00Z");
        CommitMetadata commit = new CommitMetadata(
                "a81f32c",
                "Alice",
                "alice@example.com",
                "Update auth security config and service",
                now,
                List.of("parent1"),
                false,
                4,
                900,
                250,
                List.of(
                        new FileChange("src/main/java/AuthService.java", null, ChangeType.MODIFIED, 600, 150, false),
                        new FileChange("src/main/java/SecurityConfig.java", null, ChangeType.MODIFIED, 200, 50, false),
                        new FileChange("src/main/resources/application.yml", null, ChangeType.MODIFIED, 50, 25, false),
                        new FileChange("pom.xml", null, ChangeType.MODIFIED, 50, 25, false)
                )
        );

        Map<String, HotspotResult> hotspots = Map.of(
                "src/main/java/AuthService.java",
                new HotspotResult("src/main/java/AuthService.java", 15, 8, 4, 1000, 300, now, 92.0, HotspotLevel.HIGH, false),
                "src/main/java/SecurityConfig.java",
                new HotspotResult("src/main/java/SecurityConfig.java", 10, 6, 3, 400, 100, now, 78.0, HotspotLevel.HIGH, false),
                "src/main/resources/application.yml",
                new HotspotResult("src/main/resources/application.yml", 8, 4, 2, 100, 40, now, 72.0, HotspotLevel.HIGH, false),
                "pom.xml",
                new HotspotResult("pom.xml", 7, 3, 2, 100, 20, now, 70.0, HotspotLevel.HIGH, false)
        );

        List<FileRelationship> coChanges = List.of(
                new FileRelationship("src/main/java/AuthService.java", "src/main/java/SecurityConfig.java", 6, 7, 7, 8, 0.75),
                new FileRelationship("pom.xml", "src/main/resources/application.yml", 4, 5, 5, 6, 0.67)
        );

        RiskAssessment assessment = riskScorer.assessCommit(commit, hotspots, coChanges);

        assertThat(assessment.commitHash()).isEqualTo("a81f32c");
        assertThat(assessment.changeSizeScore()).isEqualTo(25);
        assertThat(assessment.hotspotInvolvementScore()).isEqualTo(25);
        assertThat(assessment.criticalFilesScore()).isEqualTo(20); // 10 + 8 + 8 = 26 -> capped at 20
        assertThat(assessment.relatedFilesScore()).isEqualTo(12); // min(10, 8) + round(0.75 * 5) = 8 + 4
        assertThat(assessment.recentActivityScore()).isEqualTo(15); // maxRecent=8 -> 15
        assertThat(assessment.riskScore()).isEqualTo(97);
        assertThat(assessment.riskLevel()).isEqualTo(RiskLevel.HIGH);
        assertThat(assessment.criticalFilesTouched()).containsExactlyInAnyOrder(
                "src/main/java/SecurityConfig.java",
                "src/main/resources/application.yml",
                "pom.xml"
        );
        assertThat(assessment.explanation().reasons()).hasSize(5);
        assertThat(assessment.recommendation()).contains("Prioritize manual code review");
    }

    @Test
    void scoresZeroLineCommitAsZeroLowRiskWithExplanation() {
        CommitMetadata emptyCommit = new CommitMetadata(
                "0000000", "Dev", "dev@example.com", "Empty marker",
                Instant.now(), List.of(), false, 0, 0, 0, List.of()
        );

        RiskAssessment assessment = riskScorer.assessCommit(emptyCommit, Map.of(), List.of());

        assertThat(assessment.riskScore()).isZero();
        assertThat(assessment.riskLevel()).isEqualTo(RiskLevel.LOW);
        assertThat(assessment.explanation().reasons()).isNotEmpty();
    }
}
