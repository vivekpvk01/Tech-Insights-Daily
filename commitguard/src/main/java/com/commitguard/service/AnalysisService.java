package com.commitguard.service;

import com.commitguard.analyzer.CoChangeAnalyzer;
import com.commitguard.analyzer.CoChangeResult;
import com.commitguard.analyzer.CommitMetadata;
import com.commitguard.analyzer.CommitMetadata.FileChange;
import com.commitguard.analyzer.FileRelationship;
import com.commitguard.analyzer.GitRepositoryAnalyzer;
import com.commitguard.analyzer.GitRepositoryAnalyzer.RepositorySnapshot;
import com.commitguard.analyzer.HotspotAnalyzer;
import com.commitguard.analyzer.HotspotResult;
import com.commitguard.analyzer.HotspotResult.HotspotLevel;
import com.commitguard.dto.response.AnalysisRunResponse;
import com.commitguard.dto.response.CoChangeResponse;
import com.commitguard.dto.response.CommitResponse;
import com.commitguard.dto.response.CommitResponse.CommitFileResponse;
import com.commitguard.dto.response.HotspotResponse;
import com.commitguard.dto.response.PagedResponse;
import com.commitguard.dto.response.RiskAssessmentResponse;
import com.commitguard.entity.AnalysisRunEntity;
import com.commitguard.entity.AnalysisRunEntity.AnalysisStatus;
import com.commitguard.entity.CommitEntity;
import com.commitguard.entity.CommitFileEntity;
import com.commitguard.entity.FileMetricEntity;
import com.commitguard.entity.RepositoryEntity;
import com.commitguard.entity.RiskAssessmentEntity;
import com.commitguard.entity.RiskFactorDetails;
import com.commitguard.exception.AnalysisExecutionException;
import com.commitguard.exception.InvalidRepositoryException;
import com.commitguard.exception.RepositoryNotFoundException;
import com.commitguard.report.ReportGenerator;
import com.commitguard.repository.AnalysisRunJpaRepository;
import com.commitguard.repository.CommitJpaRepository;
import com.commitguard.repository.FileMetricJpaRepository;
import com.commitguard.repository.RepositoryJpaRepository;
import com.commitguard.repository.RiskAssessmentJpaRepository;
import com.commitguard.risk.RiskAssessment;
import com.commitguard.risk.RiskLevel;
import com.commitguard.risk.RiskScorer;
import com.commitguard.service.GitRepositoryValidator.ValidatedRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Coordinates repository validation, JGit history extraction, hotspot/co-change/risk
 * computation, and isolated transactional persistence of each {@link AnalysisRunEntity}.
 */
@Service
public class AnalysisService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_ERROR_MESSAGE_LENGTH = 2000;

    private final RepositoryService repositoryService;
    private final GitRepositoryValidator gitRepositoryValidator;
    private final GitRepositoryAnalyzer gitRepositoryAnalyzer;
    private final HotspotAnalyzer hotspotAnalyzer;
    private final CoChangeAnalyzer coChangeAnalyzer;
    private final RiskScorer riskScorer;
    private final ReportGenerator reportGenerator;
    private final RepositoryJpaRepository repositoryJpaRepository;
    private final AnalysisRunJpaRepository analysisRunJpaRepository;
    private final CommitJpaRepository commitJpaRepository;
    private final FileMetricJpaRepository fileMetricJpaRepository;
    private final RiskAssessmentJpaRepository riskAssessmentJpaRepository;
    private final TransactionTemplate requiresNewTx;

    public AnalysisService(
            RepositoryService repositoryService,
            GitRepositoryValidator gitRepositoryValidator,
            GitRepositoryAnalyzer gitRepositoryAnalyzer,
            HotspotAnalyzer hotspotAnalyzer,
            CoChangeAnalyzer coChangeAnalyzer,
            RiskScorer riskScorer,
            ReportGenerator reportGenerator,
            RepositoryJpaRepository repositoryJpaRepository,
            AnalysisRunJpaRepository analysisRunJpaRepository,
            CommitJpaRepository commitJpaRepository,
            FileMetricJpaRepository fileMetricJpaRepository,
            RiskAssessmentJpaRepository riskAssessmentJpaRepository,
            PlatformTransactionManager transactionManager
    ) {
        this.repositoryService = repositoryService;
        this.gitRepositoryValidator = gitRepositoryValidator;
        this.gitRepositoryAnalyzer = gitRepositoryAnalyzer;
        this.hotspotAnalyzer = hotspotAnalyzer;
        this.coChangeAnalyzer = coChangeAnalyzer;
        this.riskScorer = riskScorer;
        this.reportGenerator = reportGenerator;
        this.repositoryJpaRepository = repositoryJpaRepository;
        this.analysisRunJpaRepository = analysisRunJpaRepository;
        this.commitJpaRepository = commitJpaRepository;
        this.fileMetricJpaRepository = fileMetricJpaRepository;
        this.riskAssessmentJpaRepository = riskAssessmentJpaRepository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Executes repository analysis synchronously while ensuring failed runs are marked
     * {@code FAILED} without overwriting or corrupting previous completed analysis runs.
     */
    public AnalysisRunResponse analyzeRepository(Long repositoryId) {
        RunContext runContext = requiresNewTx.execute(status -> createRunningAnalysis(repositoryId));
        if (runContext == null) {
            throw new AnalysisExecutionException("Failed to initialize analysis run for repository: " + repositoryId);
        }

        try {
            ValidatedRepository validated = gitRepositoryValidator.validate(runContext.localPath());
            RepositorySnapshot snapshot = gitRepositoryAnalyzer.analyzeRepository(
                    Path.of(validated.canonicalPath()),
                    runContext.defaultBranch()
            );

            List<CommitMetadata> commits = snapshot.commits();
            List<HotspotResult> hotspots = hotspotAnalyzer.analyze(commits);
            CoChangeResult coChangeResult = coChangeAnalyzer.analyze(commits);
            List<RiskAssessment> assessments = riskScorer.assessAll(
                    commits, hotspots, coChangeResult.relationships());

            return requiresNewTx.execute(status -> persistCompletedRun(
                    repositoryId,
                    runContext.runId(),
                    snapshot.branch(),
                    commits,
                    hotspots,
                    assessments
            ));
        } catch (InvalidRepositoryException ex) {
            markRunFailed(runContext.runId(), ex.getMessage());
            throw ex;
        } catch (AnalysisExecutionException ex) {
            markRunFailed(runContext.runId(), ex.getMessage());
            throw ex;
        } catch (RuntimeException ex) {
            markRunFailed(runContext.runId(), ex.getMessage());
            throw new AnalysisExecutionException("Repository analysis failed: " + ex.getMessage(), ex);
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<CommitResponse> getCommits(Long repositoryId, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must be non-negative.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Page size must be between 1 and " + MAX_PAGE_SIZE + ".");
        }
        getLatestCompletedRunOrThrow(repositoryId);

        Page<CommitEntity> commitPage = commitJpaRepository.findByRepositoryIdOrderByCommittedAtDesc(
                repositoryId, PageRequest.of(page, size));

        List<CommitResponse> content = commitPage.getContent().stream()
                .map(this::toCommitResponse)
                .toList();

        return new PagedResponse<>(
                content,
                commitPage.getNumber(),
                commitPage.getSize(),
                commitPage.getTotalElements(),
                commitPage.getTotalPages(),
                commitPage.isLast()
        );
    }

    @Transactional(readOnly = true)
    public List<HotspotResponse> getHotspots(Long repositoryId) {
        AnalysisRunEntity latestRun = getLatestCompletedRunOrThrow(repositoryId);
        return fileMetricJpaRepository.findByAnalysisRunIdOrderByHotspotScoreDesc(latestRun.getId()).stream()
                .map(reportGenerator::toHotspotResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RiskAssessmentResponse> getRisks(Long repositoryId, RiskLevel level) {
        AnalysisRunEntity latestRun = getLatestCompletedRunOrThrow(repositoryId);
        List<RiskAssessmentEntity> entities = (level != null)
                ? riskAssessmentJpaRepository.findByAnalysisRunIdAndRiskLevelWithCommitOrderByRiskScoreDesc(
                        latestRun.getId(), level)
                : riskAssessmentJpaRepository.findByAnalysisRunIdWithCommitOrderByRiskScoreDesc(latestRun.getId());

        return entities.stream()
                .map(reportGenerator::toRiskResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CoChangeResponse> getCoChanges(Long repositoryId) {
        getLatestCompletedRunOrThrow(repositoryId);
        List<CommitEntity> commits = commitJpaRepository.findWithFilesByRepositoryId(repositoryId);
        List<FileRelationship> relationships = computeCoChangesFromPersistedCommits(commits);
        return relationships.stream()
                .map(r -> new CoChangeResponse(
                        r.fileA(),
                        r.fileB(),
                        r.coChangeCount(),
                        r.fileACommitCount(),
                        r.fileBCommitCount(),
                        r.unionCommitCount(),
                        r.jaccardSimilarity()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public AnalysisRunEntity getLatestCompletedRunOrThrow(Long repositoryId) {
        if (!repositoryJpaRepository.existsById(repositoryId)) {
            throw new RepositoryNotFoundException(repositoryId);
        }
        return analysisRunJpaRepository
                .findFirstByRepositoryIdAndStatusOrderByIdDesc(repositoryId, AnalysisStatus.COMPLETED)
                .orElseThrow(() -> new IllegalStateException(
                        "Repository " + repositoryId + " has no completed analysis runs yet. "
                                + "Trigger POST /api/repositories/" + repositoryId + "/analyze first."));
    }

    public List<FileRelationship> computeCoChangesFromPersistedCommits(List<CommitEntity> commitEntities) {
        if (commitEntities == null || commitEntities.isEmpty()) {
            return List.of();
        }
        List<CommitMetadata> reconstructed = commitEntities.stream()
                .map(this::toCommitMetadata)
                .toList();
        return coChangeAnalyzer.analyze(reconstructed).relationships();
    }

    private RunContext createRunningAnalysis(Long repositoryId) {
        RepositoryEntity repo = repositoryService.getEntityOrThrow(repositoryId);
        AnalysisRunEntity run = new AnalysisRunEntity();
        run.setRepository(repo);
        run.setStatus(AnalysisStatus.RUNNING);
        run.setStartTime(Instant.now());
        AnalysisRunEntity saved = analysisRunJpaRepository.save(run);
        return new RunContext(saved.getId(), repo.getLocalPath(), repo.getDefaultBranch());
    }

    private AnalysisRunResponse persistCompletedRun(
            Long repositoryId,
            Long runId,
            String resolvedBranch,
            List<CommitMetadata> commits,
            List<HotspotResult> hotspots,
            List<RiskAssessment> assessments
    ) {
        RepositoryEntity repo = repositoryService.getEntityOrThrow(repositoryId);
        AnalysisRunEntity run = analysisRunJpaRepository.findById(runId)
                .orElseThrow(() -> new AnalysisExecutionException("Analysis run disappeared: " + runId));

        Instant completedAt = Instant.now();
        repo.setDefaultBranch(resolvedBranch);
        repo.setLastAnalyzedAt(completedAt);
        repositoryJpaRepository.save(repo);

        Map<String, CommitEntity> existingCommitsByHash = new HashMap<>();
        for (CommitEntity existing : commitJpaRepository.findByRepositoryId(repositoryId)) {
            existingCommitsByHash.put(existing.getCommitHash(), existing);
        }

        List<CommitEntity> newCommits = new ArrayList<>();
        for (CommitMetadata metadata : commits) {
            if (existingCommitsByHash.containsKey(metadata.commitHash())) {
                continue;
            }
            CommitEntity entity = new CommitEntity();
            entity.setRepository(repo);
            entity.setCommitHash(metadata.commitHash());
            entity.setAuthor(truncate(metadata.authorName(), 255));
            entity.setAuthorEmail(truncate(metadata.authorEmail(), 255));
            entity.setMessage(metadata.message());
            entity.setCommittedAt(metadata.committedAt());
            entity.setInsertions(metadata.insertions());
            entity.setDeletions(metadata.deletions());
            entity.setFilesChanged(metadata.filesChanged());

            for (FileChange change : metadata.fileChanges()) {
                CommitFileEntity fileEntity = new CommitFileEntity();
                fileEntity.setFilePath(change.filePath());
                fileEntity.setChangeType(change.changeType());
                fileEntity.setInsertions(change.insertions());
                fileEntity.setDeletions(change.deletions());
                entity.addFile(fileEntity);
            }
            newCommits.add(entity);
        }

        if (!newCommits.isEmpty()) {
            List<CommitEntity> savedCommits = commitJpaRepository.saveAll(newCommits);
            for (CommitEntity saved : savedCommits) {
                existingCommitsByHash.put(saved.getCommitHash(), saved);
            }
        }

        List<FileMetricEntity> metricEntities = hotspots.stream()
                .map(h -> toFileMetricEntity(run, h))
                .toList();
        if (!metricEntities.isEmpty()) {
            fileMetricJpaRepository.saveAll(metricEntities);
        }

        List<RiskAssessmentEntity> riskEntities = new ArrayList<>(assessments.size());
        int highRiskCount = 0;
        for (RiskAssessment assessment : assessments) {
            CommitEntity commitEntity = existingCommitsByHash.get(assessment.commitHash());
            if (commitEntity == null) {
                continue;
            }
            if (assessment.riskLevel() == RiskLevel.HIGH) {
                highRiskCount++;
            }
            riskEntities.add(toRiskAssessmentEntity(run, commitEntity, assessment, completedAt));
        }
        if (!riskEntities.isEmpty()) {
            riskAssessmentJpaRepository.saveAll(riskEntities);
        }

        int highHotspots = (int) hotspots.stream()
                .filter(h -> h.hotspotLevel() == HotspotLevel.HIGH)
                .count();

        run.setStatus(AnalysisStatus.COMPLETED);
        run.setEndTime(completedAt);
        run.setCommitsAnalyzed(commits.size());
        analysisRunJpaRepository.save(run);

        return new AnalysisRunResponse(
                repositoryId,
                runId,
                AnalysisStatus.COMPLETED.name(),
                commits.size(),
                highHotspots,
                highRiskCount,
                run.getStartTime(),
                completedAt,
                null
        );
    }

    private void markRunFailed(Long runId, String errorMessage) {
        requiresNewTx.executeWithoutResult(status -> analysisRunJpaRepository.findById(runId).ifPresent(run -> {
            run.setStatus(AnalysisStatus.FAILED);
            run.setEndTime(Instant.now());
            run.setErrorMessage(truncate(errorMessage != null ? errorMessage : "Unknown error", MAX_ERROR_MESSAGE_LENGTH));
            analysisRunJpaRepository.save(run);
        }));
    }

    private FileMetricEntity toFileMetricEntity(AnalysisRunEntity run, HotspotResult hotspot) {
        FileMetricEntity entity = new FileMetricEntity();
        entity.setAnalysisRun(run);
        entity.setFilePath(hotspot.filePath());
        entity.setChangeCount(hotspot.changeCount());
        entity.setRecentChangeCount(hotspot.recentChangeCount());
        entity.setContributorCount(hotspot.contributorCount());
        entity.setTotalInsertions(hotspot.totalInsertions());
        entity.setTotalDeletions(hotspot.totalDeletions());
        entity.setLastModifiedAt(hotspot.lastModifiedAt());
        entity.setHotspotScore(BigDecimal.valueOf(hotspot.hotspotScore()));
        entity.setHotspotLevel(hotspot.hotspotLevel());
        return entity;
    }

    private RiskAssessmentEntity toRiskAssessmentEntity(
            AnalysisRunEntity run,
            CommitEntity commitEntity,
            RiskAssessment assessment,
            Instant assessedAt
    ) {
        RiskAssessmentEntity entity = new RiskAssessmentEntity();
        entity.setAnalysisRun(run);
        entity.setCommit(commitEntity);
        entity.setRiskScore(assessment.riskScore());
        entity.setRiskLevel(assessment.riskLevel());
        entity.setAssessedAt(assessedAt);
        entity.setFactorDetails(new RiskFactorDetails(
                assessment.changeSizeScore(),
                assessment.hotspotInvolvementScore(),
                assessment.criticalFilesScore(),
                assessment.relatedFilesScore(),
                assessment.recentActivityScore(),
                assessment.criticalFilesTouched(),
                assessment.explanation().reasons(),
                assessment.recommendation()
        ));
        return entity;
    }

    private CommitResponse toCommitResponse(CommitEntity entity) {
        List<CommitFileResponse> files = entity.getFiles().stream()
                .map(f -> new CommitFileResponse(
                        f.getFilePath(),
                        f.getChangeType().name(),
                        f.getInsertions(),
                        f.getDeletions()
                ))
                .toList();
        return new CommitResponse(
                entity.getCommitHash(),
                entity.getAuthor(),
                entity.getAuthorEmail(),
                entity.getMessage(),
                entity.getCommittedAt(),
                entity.getFilesChanged(),
                entity.getInsertions(),
                entity.getDeletions(),
                files
        );
    }

    private CommitMetadata toCommitMetadata(CommitEntity entity) {
        List<FileChange> changes = entity.getFiles().stream()
                .map(f -> new FileChange(
                        f.getFilePath(),
                        null,
                        f.getChangeType(),
                        f.getInsertions(),
                        f.getDeletions(),
                        false
                ))
                .toList();
        return new CommitMetadata(
                entity.getCommitHash(),
                entity.getAuthor(),
                entity.getAuthorEmail(),
                entity.getMessage(),
                entity.getCommittedAt(),
                List.of(),
                false,
                entity.getFilesChanged(),
                entity.getInsertions(),
                entity.getDeletions(),
                changes
        );
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    private record RunContext(Long runId, String localPath, String defaultBranch) {
    }
}
