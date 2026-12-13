package com.commitguard.service;

import com.commitguard.dto.request.RegisterRepositoryRequest;
import com.commitguard.dto.response.DeleteRepositoryResponse;
import com.commitguard.dto.response.RepositoryResponse;
import com.commitguard.entity.RepositoryEntity;
import com.commitguard.exception.DuplicateRepositoryException;
import com.commitguard.exception.RepositoryNotFoundException;
import com.commitguard.repository.AnalysisRunJpaRepository;
import com.commitguard.repository.CommitFileJpaRepository;
import com.commitguard.repository.CommitJpaRepository;
import com.commitguard.repository.FileMetricJpaRepository;
import com.commitguard.repository.RepositoryJpaRepository;
import com.commitguard.repository.RiskAssessmentJpaRepository;
import com.commitguard.service.GitRepositoryValidator.ValidatedRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class RepositoryService {

    private final RepositoryJpaRepository repositoryJpaRepository;
    private final AnalysisRunJpaRepository analysisRunJpaRepository;
    private final CommitJpaRepository commitJpaRepository;
    private final CommitFileJpaRepository commitFileJpaRepository;
    private final FileMetricJpaRepository fileMetricJpaRepository;
    private final RiskAssessmentJpaRepository riskAssessmentJpaRepository;
    private final GitRepositoryValidator gitRepositoryValidator;

    public RepositoryService(
            RepositoryJpaRepository repositoryJpaRepository,
            AnalysisRunJpaRepository analysisRunJpaRepository,
            CommitJpaRepository commitJpaRepository,
            CommitFileJpaRepository commitFileJpaRepository,
            FileMetricJpaRepository fileMetricJpaRepository,
            RiskAssessmentJpaRepository riskAssessmentJpaRepository,
            GitRepositoryValidator gitRepositoryValidator
    ) {
        this.repositoryJpaRepository = repositoryJpaRepository;
        this.analysisRunJpaRepository = analysisRunJpaRepository;
        this.commitJpaRepository = commitJpaRepository;
        this.commitFileJpaRepository = commitFileJpaRepository;
        this.fileMetricJpaRepository = fileMetricJpaRepository;
        this.riskAssessmentJpaRepository = riskAssessmentJpaRepository;
        this.gitRepositoryValidator = gitRepositoryValidator;
    }

    @Transactional
    public RepositoryResponse registerRepository(RegisterRepositoryRequest request) {
        ValidatedRepository validated = gitRepositoryValidator.validate(request.localPath());

        if (repositoryJpaRepository.existsByLocalPath(validated.canonicalPath())) {
            throw new DuplicateRepositoryException(
                    "Repository is already registered for path: " + validated.canonicalPath());
        }

        String resolvedName = (request.name() != null && !request.name().isBlank())
                ? request.name().trim()
                : validated.directoryName();

        if (repositoryJpaRepository.existsByNameIgnoreCase(resolvedName)) {
            throw new DuplicateRepositoryException(
                    "Repository with name '" + resolvedName + "' is already registered.");
        }

        RepositoryEntity entity = new RepositoryEntity();
        entity.setName(resolvedName);
        entity.setLocalPath(validated.canonicalPath());
        entity.setDefaultBranch(validated.defaultBranch());
        entity.setCreatedAt(Instant.now());

        RepositoryEntity saved = repositoryJpaRepository.save(entity);
        return toResponse(saved, "REGISTERED", "Repository registered successfully");
    }

    @Transactional(readOnly = true)
    public List<RepositoryResponse> listRepositories() {
        return repositoryJpaRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(repo -> toResponse(
                        repo,
                        repo.getLastAnalyzedAt() != null ? "ANALYZED" : "REGISTERED",
                        null
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public RepositoryResponse getRepository(Long id) {
        RepositoryEntity entity = getEntityOrThrow(id);
        String status = entity.getLastAnalyzedAt() != null ? "ANALYZED" : "REGISTERED";
        return toResponse(entity, status, null);
    }

    /**
     * Removes repository registration and its persisted analysis metadata from PostgreSQL
     * without deleting or altering the local Git directory on disk.
     */
    @Transactional
    public DeleteRepositoryResponse deleteRepository(Long id) {
        RepositoryEntity entity = getEntityOrThrow(id);

        riskAssessmentJpaRepository.deleteByRepositoryId(id);
        fileMetricJpaRepository.deleteByRepositoryId(id);
        analysisRunJpaRepository.deleteByRepositoryId(id);
        commitFileJpaRepository.deleteByRepositoryId(id);
        commitJpaRepository.deleteByRepositoryId(id);
        repositoryJpaRepository.delete(entity);

        return new DeleteRepositoryResponse(
                id,
                "DELETED",
                "Repository registration removed successfully; local Git files were not modified"
        );
    }

    @Transactional(readOnly = true)
    public RepositoryEntity getEntityOrThrow(Long id) {
        return repositoryJpaRepository.findById(id)
                .orElseThrow(() -> new RepositoryNotFoundException(id));
    }

    private RepositoryResponse toResponse(RepositoryEntity entity, String status, String message) {
        return new RepositoryResponse(
                entity.getId(),
                entity.getName(),
                entity.getLocalPath(),
                entity.getDefaultBranch(),
                status,
                message,
                entity.getCreatedAt(),
                entity.getLastAnalyzedAt()
        );
    }
}
