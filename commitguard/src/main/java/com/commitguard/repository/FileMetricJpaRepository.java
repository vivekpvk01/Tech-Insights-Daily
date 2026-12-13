package com.commitguard.repository;

import com.commitguard.entity.FileMetricEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FileMetricJpaRepository extends JpaRepository<FileMetricEntity, Long> {

    List<FileMetricEntity> findByAnalysisRunIdOrderByHotspotScoreDesc(Long analysisRunId);

    @Modifying
    @Query("DELETE FROM FileMetricEntity fm WHERE fm.analysisRun.repository.id = :repoId")
    void deleteByRepositoryId(@Param("repoId") Long repoId);
}
