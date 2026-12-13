package com.commitguard.service;

import com.commitguard.dto.request.RegisterRepositoryRequest;
import com.commitguard.dto.response.DeleteRepositoryResponse;
import com.commitguard.dto.response.RepositoryResponse;
import com.commitguard.entity.RepositoryEntity;
import com.commitguard.exception.DuplicateRepositoryException;
import com.commitguard.repository.AnalysisRunJpaRepository;
import com.commitguard.repository.CommitFileJpaRepository;
import com.commitguard.repository.CommitJpaRepository;
import com.commitguard.repository.FileMetricJpaRepository;
import com.commitguard.repository.RepositoryJpaRepository;
import com.commitguard.repository.RiskAssessmentJpaRepository;
import com.commitguard.service.GitRepositoryValidator.ValidatedRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RepositoryServiceTest {

    @Mock
    private RepositoryJpaRepository repositoryJpaRepository;
    @Mock
    private AnalysisRunJpaRepository analysisRunJpaRepository;
    @Mock
    private CommitJpaRepository commitJpaRepository;
    @Mock
    private CommitFileJpaRepository commitFileJpaRepository;
    @Mock
    private FileMetricJpaRepository fileMetricJpaRepository;
    @Mock
    private RiskAssessmentJpaRepository riskAssessmentJpaRepository;
    @Mock
    private GitRepositoryValidator gitRepositoryValidator;

    private RepositoryService service;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        service = new RepositoryService(
                repositoryJpaRepository,
                analysisRunJpaRepository,
                commitJpaRepository,
                commitFileJpaRepository,
                fileMetricJpaRepository,
                riskAssessmentJpaRepository,
                gitRepositoryValidator
        );
    }

    @Test
    void registersNewRepositorySuccessfully() {
        when(gitRepositoryValidator.validate("D:/Projects/MyApp"))
                .thenReturn(new ValidatedRepository("D:/Projects/MyApp", "MyApp", "main"));
        when(repositoryJpaRepository.existsByLocalPath("D:/Projects/MyApp")).thenReturn(false);
        when(repositoryJpaRepository.existsByNameIgnoreCase("MyApplication")).thenReturn(false);
        when(repositoryJpaRepository.save(any(RepositoryEntity.class))).thenAnswer(inv -> {
            RepositoryEntity e = inv.getArgument(0);
            e.setId(1L);
            return e;
        });

        RepositoryResponse res = service.registerRepository(
                new RegisterRepositoryRequest("MyApplication", "D:/Projects/MyApp"));

        assertThat(res.id()).isEqualTo(1L);
        assertThat(res.name()).isEqualTo("MyApplication");
        assertThat(res.status()).isEqualTo("REGISTERED");
        assertThat(res.defaultBranch()).isEqualTo("main");
    }

    @Test
    void rejectsDuplicateCanonicalPath() {
        when(gitRepositoryValidator.validate("D:/Projects/MyApp"))
                .thenReturn(new ValidatedRepository("D:/Projects/MyApp", "MyApp", "main"));
        when(repositoryJpaRepository.existsByLocalPath("D:/Projects/MyApp")).thenReturn(true);

        assertThatThrownBy(() -> service.registerRepository(
                new RegisterRepositoryRequest("MyApp", "D:/Projects/MyApp")))
                .isInstanceOf(DuplicateRepositoryException.class);
    }

    @Test
    void deleteRemovesOnlyDatabaseRegistrationAndLeavesDiskIntact() throws Exception {
        Path repoOnDisk = Files.createDirectories(tempDir.resolve("real-repo"));
        Path marker = Files.writeString(repoOnDisk.resolve("keep.txt"), "safe");

        RepositoryEntity entity = new RepositoryEntity();
        entity.setId(5L);
        entity.setName("real-repo");
        entity.setLocalPath(repoOnDisk.toString());
        entity.setCreatedAt(Instant.now());

        when(repositoryJpaRepository.findById(5L)).thenReturn(Optional.of(entity));

        DeleteRepositoryResponse response = service.deleteRepository(5L);

        assertThat(response.status()).isEqualTo("DELETED");
        verify(riskAssessmentJpaRepository).deleteByRepositoryId(5L);
        verify(fileMetricJpaRepository).deleteByRepositoryId(5L);
        verify(analysisRunJpaRepository).deleteByRepositoryId(5L);
        verify(commitFileJpaRepository).deleteByRepositoryId(5L);
        verify(commitJpaRepository).deleteByRepositoryId(5L);
        verify(repositoryJpaRepository).delete(entity);
        assertThat(Files.exists(marker)).isTrue();
    }
}
