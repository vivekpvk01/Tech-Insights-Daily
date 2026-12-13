package com.commitguard.repository;

import com.commitguard.entity.RiskAssessmentEntity;
import com.commitguard.risk.RiskLevel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RiskAssessmentJpaRepository extends JpaRepository<RiskAssessmentEntity, Long> {

    @Query("SELECT ra FROM RiskAssessmentEntity ra JOIN FETCH ra.commit "
            + "WHERE ra.analysisRun.id = :runId ORDER BY ra.riskScore DESC, ra.id ASC")
    List<RiskAssessmentEntity> findByAnalysisRunIdWithCommitOrderByRiskScoreDesc(@Param("runId") Long runId);

    @Query("SELECT ra FROM RiskAssessmentEntity ra JOIN FETCH ra.commit "
            + "WHERE ra.analysisRun.id = :runId AND ra.riskLevel = :level ORDER BY ra.riskScore DESC, ra.id ASC")
    List<RiskAssessmentEntity> findByAnalysisRunIdAndRiskLevelWithCommitOrderByRiskScoreDesc(
            @Param("runId") Long runId,
            @Param("level") RiskLevel level
    );

    @Modifying
    @Query("DELETE FROM RiskAssessmentEntity ra WHERE ra.analysisRun.repository.id = :repoId")
    void deleteByRepositoryId(@Param("repoId") Long repoId);
}
