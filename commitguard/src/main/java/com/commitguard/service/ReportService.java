package com.commitguard.service;

import com.commitguard.analyzer.FileRelationship;
import com.commitguard.entity.AnalysisRunEntity;
import com.commitguard.entity.CommitEntity;
import com.commitguard.entity.FileMetricEntity;
import com.commitguard.entity.RepositoryEntity;
import com.commitguard.entity.RiskAssessmentEntity;
import com.commitguard.report.ReportDTO;
import com.commitguard.report.ReportGenerator;
import com.commitguard.report.RepositorySummary;
import com.commitguard.repository.CommitJpaRepository;
import com.commitguard.repository.FileMetricJpaRepository;
import com.commitguard.repository.RiskAssessmentJpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ReportService {

    private final RepositoryService repositoryService;
    private final AnalysisService analysisService;
    private final CommitJpaRepository commitJpaRepository;
    private final FileMetricJpaRepository fileMetricJpaRepository;
    private final RiskAssessmentJpaRepository riskAssessmentJpaRepository;
    private final ReportGenerator reportGenerator;

    public ReportService(
            RepositoryService repositoryService,
            AnalysisService analysisService,
            CommitJpaRepository commitJpaRepository,
            FileMetricJpaRepository fileMetricJpaRepository,
            RiskAssessmentJpaRepository riskAssessmentJpaRepository,
            ReportGenerator reportGenerator
    ) {
        this.repositoryService = repositoryService;
        this.analysisService = analysisService;
        this.commitJpaRepository = commitJpaRepository;
        this.fileMetricJpaRepository = fileMetricJpaRepository;
        this.riskAssessmentJpaRepository = riskAssessmentJpaRepository;
        this.reportGenerator = reportGenerator;
    }

    @Transactional(readOnly = true)
    public RepositorySummary getSummary(Long repositoryId) {
        RepositoryEntity repository = repositoryService.getEntityOrThrow(repositoryId);
        AnalysisRunEntity run = analysisService.getLatestCompletedRunOrThrow(repositoryId);
        List<CommitEntity> commits = commitJpaRepository.findByRepositoryId(repositoryId);
        List<FileMetricEntity> metrics = fileMetricJpaRepository.findByAnalysisRunIdOrderByHotspotScoreDesc(run.getId());
        List<RiskAssessmentEntity> assessments =
                riskAssessmentJpaRepository.findByAnalysisRunIdWithCommitOrderByRiskScoreDesc(run.getId());

        return reportGenerator.buildSummary(repository, run, commits, metrics, assessments);
    }

    @Transactional(readOnly = true)
    public ReportDTO getReport(Long repositoryId) {
        RepositoryEntity repository = repositoryService.getEntityOrThrow(repositoryId);
        AnalysisRunEntity run = analysisService.getLatestCompletedRunOrThrow(repositoryId);
        List<CommitEntity> commitsWithFiles = commitJpaRepository.findWithFilesByRepositoryId(repositoryId);
        List<FileMetricEntity> metrics = fileMetricJpaRepository.findByAnalysisRunIdOrderByHotspotScoreDesc(run.getId());
        List<RiskAssessmentEntity> assessments =
                riskAssessmentJpaRepository.findByAnalysisRunIdWithCommitOrderByRiskScoreDesc(run.getId());
        List<FileRelationship> coChanges = analysisService.computeCoChangesFromPersistedCommits(commitsWithFiles);

        return reportGenerator.buildReport(repository, run, commitsWithFiles, metrics, assessments, coChanges);
    }

    @Transactional(readOnly = true)
    public String getCsvReport(Long repositoryId) {
        return reportGenerator.toCsv(getReport(repositoryId));
    }
}
