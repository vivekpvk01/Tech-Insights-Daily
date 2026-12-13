package com.commitguard.report;

import com.commitguard.analyzer.FileRelationship;
import com.commitguard.analyzer.HotspotResult.HotspotLevel;
import com.commitguard.entity.AnalysisRunEntity;
import com.commitguard.entity.AnalysisRunEntity.AnalysisStatus;
import com.commitguard.entity.CommitEntity;
import com.commitguard.entity.FileMetricEntity;
import com.commitguard.entity.RepositoryEntity;
import com.commitguard.entity.RiskAssessmentEntity;
import com.commitguard.entity.RiskFactorDetails;
import com.commitguard.risk.RiskLevel;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReportGeneratorTest {

    private final ReportGenerator generator = new ReportGenerator();

    @Test
    void buildsSummaryFullReportAndEscapedCsv() {
        Instant now = Instant.parse("2026-06-01T12:00:00Z");
        RepositoryEntity repo = new RepositoryEntity();
        repo.setId(1L);
        repo.setName("CommitGuard");
        repo.setLocalPath("D:/Projects/CommitGuard");
        repo.setDefaultBranch("main");
        repo.setLastAnalyzedAt(now);

        AnalysisRunEntity run = new AnalysisRunEntity();
        run.setId(10L);
        run.setRepository(repo);
        run.setStatus(AnalysisStatus.COMPLETED);
        run.setCommitsAnalyzed(2);
        run.setEndTime(now);

        CommitEntity c1 = new CommitEntity();
        c1.setCommitHash("abc1234");
        c1.setAuthor("Alice");
        c1.setAuthorEmail("alice@example.com");
        c1.setMessage("Update AuthService");
        c1.setCommittedAt(now);
        c1.setInsertions(300);
        c1.setDeletions(50);
        c1.setFilesChanged(2);

        CommitEntity c2 = new CommitEntity();
        c2.setCommitHash("def5678");
        c2.setAuthor("Bob");
        c2.setAuthorEmail("bob@example.com");
        c2.setMessage("Minor docs update");
        c2.setCommittedAt(now);
        c2.setInsertions(10);
        c2.setDeletions(2);
        c2.setFilesChanged(1);

        FileMetricEntity m1 = new FileMetricEntity();
        m1.setFilePath("src/AuthService.java");
        m1.setChangeCount(12);
        m1.setRecentChangeCount(5);
        m1.setContributorCount(2);
        m1.setHotspotScore(new BigDecimal("88.50"));
        m1.setHotspotLevel(HotspotLevel.HIGH);

        RiskAssessmentEntity r1 = new RiskAssessmentEntity();
        r1.setCommit(c1);
        r1.setRiskScore(84);
        r1.setRiskLevel(RiskLevel.HIGH);
        r1.setFactorDetails(new RiskFactorDetails(
                15, 25, 18, 12, 14,
                List.of("pom.xml"),
                List.of("Large change, \"critical\" file pom.xml touched"),
                "Prioritize manual code review"
        ));

        RiskAssessmentEntity r2 = new RiskAssessmentEntity();
        r2.setCommit(c2);
        r2.setRiskScore(10);
        r2.setRiskLevel(RiskLevel.LOW);
        r2.setFactorDetails(new RiskFactorDetails(
                2, 0, 0, 0, 8,
                List.of(),
                List.of("Small change"),
                "Routine review sufficient"
        ));

        List<FileRelationship> coChanges = List.of(
                new FileRelationship("src/AuthController.java", "src/AuthService.java", 4, 5, 5, 6, 0.6667)
        );

        ReportDTO report = generator.buildReport(
                repo, run, List.of(c1, c2), List.of(m1), List.of(r1, r2), coChanges);

        assertThat(report.summary().totalCommitsAnalyzed()).isEqualTo(2);
        assertThat(report.summary().totalContributors()).isEqualTo(2);
        assertThat(report.summary().highRiskCommits()).isEqualTo(1);
        assertThat(report.summary().lowRiskCommits()).isEqualTo(1);
        assertThat(report.summary().averageRiskScore()).isEqualTo(47.0);
        assertThat(report.riskDistribution()).containsEntry("HIGH", 1).containsEntry("LOW", 1);
        assertThat(report.criticalFilesModified()).containsExactly("pom.xml");
        assertThat(report.disclaimer()).contains("not defect-probability predictions");

        String csv = generator.toCsv(report);
        assertThat(csv).startsWith("Section,Item,Secondary,Metric1,Metric2,Metric3,Details\n");
        assertThat(csv).contains("HOTSPOT,src/AuthService.java,HIGH,88.5,12,2");
        assertThat(csv).contains("\"Large change, \"\"critical\"\" file pom.xml touched\"");
        assertThat(csv).contains("CO_CHANGE,src/AuthController.java,src/AuthService.java,0.6667,4,6");
    }
}
