package com.commitguard.service;

import com.commitguard.analyzer.CoChangeAnalyzer;
import com.commitguard.analyzer.CoChangeResult;
import com.commitguard.analyzer.CommitMetadata;
import com.commitguard.analyzer.CommitMetadata.ChangeType;
import com.commitguard.analyzer.CommitMetadata.FileChange;
import com.commitguard.analyzer.GitRepositoryAnalyzer;
import com.commitguard.analyzer.GitRepositoryAnalyzer.RepositorySnapshot;
import com.commitguard.analyzer.HotspotAnalyzer;
import com.commitguard.config.AnalysisConfig;
import com.commitguard.dto.response.AnalysisRunResponse;
import com.commitguard.entity.AnalysisRunEntity;
import com.commitguard.entity.AnalysisRunEntity.AnalysisStatus;
import com.commitguard.entity.CommitEntity;
import com.commitguard.entity.RepositoryEntity;
import com.commitguard.exception.AnalysisExecutionException;
import com.commitguard.report.ReportGenerator;
import com.commitguard.repository.AnalysisRunJpaRepository;
import com.commitguard.repository.CommitJpaRepository;
import com.commitguard.repository.FileMetricJpaRepository;
import com.commitguard.repository.RepositoryJpaRepository;
import com.commitguard.repository.RiskAssessmentJpaRepository;
import com.commitguard.risk.RiskRuleConfig;
import com.commitguard.risk.RiskScorer;
import com.commitguard.service.GitRepositoryValidator.ValidatedRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalysisServiceTest {

    @Mock
    private RepositoryService repositoryService;
    @Mock
    private GitRepositoryValidator gitRepositoryValidator;
    @Mock
    private GitRepositoryAnalyzer gitRepositoryAnalyzer;
    @Mock
    private RepositoryJpaRepository repositoryJpaRepository;
    @Mock
    private AnalysisRunJpaRepository analysisRunJpaRepository;
    @Mock
    private CommitJpaRepository commitJpaRepository;
    @Mock
    private FileMetricJpaRepository fileMetricJpaRepository;
    @Mock
    private RiskAssessmentJpaRepository riskAssessmentJpaRepository;
    @Mock
    private PlatformTransactionManager transactionManager;

    private AnalysisService analysisService;
    private RepositoryEntity repo;

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        AnalysisConfig analysisConfig = new AnalysisConfig();
        analysisService = new AnalysisService(
                repositoryService,
                gitRepositoryValidator,
                gitRepositoryAnalyzer,
                new HotspotAnalyzer(analysisConfig),
                new CoChangeAnalyzer(analysisConfig),
                new RiskScorer(new RiskRuleConfig(), analysisConfig),
                new ReportGenerator(),
                repositoryJpaRepository,
                analysisRunJpaRepository,
                commitJpaRepository,
                fileMetricJpaRepository,
                riskAssessmentJpaRepository,
                transactionManager
        );

        repo = new RepositoryEntity();
        repo.setId(1L);
        repo.setName("Sample");
        repo.setLocalPath("D:/Projects/Sample");
        repo.setDefaultBranch("main");
        when(repositoryService.getEntityOrThrow(1L)).thenReturn(repo);
    }

    @Test
    void marksRunAsFailedWithoutSavingPartialMetricsWhenJGitFails() {
        AnalysisRunEntity run = new AnalysisRunEntity();
        run.setId(10L);
        run.setRepository(repo);
        run.setStatus(AnalysisStatus.RUNNING);
        run.setStartTime(Instant.now());

        when(analysisRunJpaRepository.save(any(AnalysisRunEntity.class))).thenAnswer(inv -> {
            AnalysisRunEntity arg = inv.getArgument(0);
            if (arg.getId() == null) {
                arg.setId(10L);
            }
            return arg;
        });
        when(analysisRunJpaRepository.findById(10L)).thenReturn(Optional.of(run));
        when(gitRepositoryValidator.validate("D:/Projects/Sample"))
                .thenReturn(new ValidatedRepository("D:/Projects/Sample", "Sample", "main"));
        when(gitRepositoryAnalyzer.analyzeRepository(Path.of("D:/Projects/Sample"), "main"))
                .thenThrow(new AnalysisExecutionException("Corrupt pack file"));

        assertThatThrownBy(() -> analysisService.analyzeRepository(1L))
                .isInstanceOf(AnalysisExecutionException.class)
                .hasMessageContaining("Corrupt pack file");

        assertThat(run.getStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(run.getErrorMessage()).contains("Corrupt pack file");
        verify(fileMetricJpaRepository, never()).saveAll(anyList());
        verify(riskAssessmentJpaRepository, never()).saveAll(anyList());
    }

    @Test
    void avoidsDuplicateCommitInsertsOnRepeatedAnalysis() {
        AnalysisRunEntity run = new AnalysisRunEntity();
        run.setId(11L);
        run.setRepository(repo);
        run.setStatus(AnalysisStatus.RUNNING);
        run.setStartTime(Instant.now());

        when(analysisRunJpaRepository.save(any(AnalysisRunEntity.class))).thenAnswer(inv -> {
            AnalysisRunEntity arg = inv.getArgument(0);
            if (arg.getId() == null) {
                arg.setId(11L);
            }
            return arg;
        });
        when(analysisRunJpaRepository.findById(11L)).thenReturn(Optional.of(run));
        when(gitRepositoryValidator.validate("D:/Projects/Sample"))
                .thenReturn(new ValidatedRepository("D:/Projects/Sample", "Sample", "main"));

        Instant now = Instant.now();
        CommitMetadata existingMeta = new CommitMetadata(
                "hash-1", "Alice", "alice@example.com", "Init", now,
                List.of(), false, 1, 10, 0,
                List.of(new FileChange("App.java", null, ChangeType.ADDED, 10, 0, false))
        );
        when(gitRepositoryAnalyzer.analyzeRepository(Path.of("D:/Projects/Sample"), "main"))
                .thenReturn(new RepositorySnapshot("main", List.of(existingMeta)));

        CommitEntity existingEntity = new CommitEntity();
        existingEntity.setId(100L);
        existingEntity.setCommitHash("hash-1");
        existingEntity.setAuthor("Alice");
        existingEntity.setCommittedAt(now);
        when(commitJpaRepository.findByRepositoryId(1L)).thenReturn(List.of(existingEntity));

        AnalysisRunResponse response = analysisService.analyzeRepository(1L);

        assertThat(response.status()).isEqualTo("COMPLETED");
        assertThat(response.commitsAnalyzed()).isEqualTo(1);
        verify(commitJpaRepository, never()).saveAll(anyList());
        verify(riskAssessmentJpaRepository).saveAll(anyList());
    }
}
