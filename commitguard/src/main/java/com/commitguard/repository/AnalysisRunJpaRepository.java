package com.commitguard.repository;

import com.commitguard.entity.AnalysisRunEntity;
import com.commitguard.entity.AnalysisRunEntity.AnalysisStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AnalysisRunJpaRepository extends JpaRepository<AnalysisRunEntity, Long> {

    Optional<AnalysisRunEntity> findFirstByRepositoryIdAndStatusOrderByIdDesc(Long repositoryId, AnalysisStatus status);

    Optional<AnalysisRunEntity> findFirstByRepositoryIdOrderByIdDesc(Long repositoryId);

    List<AnalysisRunEntity> findByRepositoryIdOrderByIdDesc(Long repositoryId);

    @Modifying
    @Query("DELETE FROM AnalysisRunEntity a WHERE a.repository.id = :repoId")
    void deleteByRepositoryId(@Param("repoId") Long repoId);
}
