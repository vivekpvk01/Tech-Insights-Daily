package com.commitguard.entity;

import com.commitguard.analyzer.HotspotResult.HotspotLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "file_metrics")
public class FileMetricEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "analysis_run_id", nullable = false)
    private AnalysisRunEntity analysisRun;

    @Column(name = "file_path", nullable = false, columnDefinition = "TEXT")
    private String filePath;

    @Column(name = "change_count", nullable = false)
    private int changeCount;

    @Column(name = "recent_change_count", nullable = false)
    private int recentChangeCount;

    @Column(name = "contributor_count", nullable = false)
    private int contributorCount;

    @Column(name = "total_insertions", nullable = false)
    private int totalInsertions;

    @Column(name = "total_deletions", nullable = false)
    private int totalDeletions;

    @Column(name = "last_modified_at")
    private Instant lastModifiedAt;

    @Column(name = "hotspot_score", nullable = false, precision = 6, scale = 2)
    private BigDecimal hotspotScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "hotspot_level", nullable = false, length = 20)
    private HotspotLevel hotspotLevel;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public AnalysisRunEntity getAnalysisRun() {
        return analysisRun;
    }

    public void setAnalysisRun(AnalysisRunEntity analysisRun) {
        this.analysisRun = analysisRun;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public int getChangeCount() {
        return changeCount;
    }

    public void setChangeCount(int changeCount) {
        this.changeCount = changeCount;
    }

    public int getRecentChangeCount() {
        return recentChangeCount;
    }

    public void setRecentChangeCount(int recentChangeCount) {
        this.recentChangeCount = recentChangeCount;
    }

    public int getContributorCount() {
        return contributorCount;
    }

    public void setContributorCount(int contributorCount) {
        this.contributorCount = contributorCount;
    }

    public int getTotalInsertions() {
        return totalInsertions;
    }

    public void setTotalInsertions(int totalInsertions) {
        this.totalInsertions = totalInsertions;
    }

    public int getTotalDeletions() {
        return totalDeletions;
    }

    public void setTotalDeletions(int totalDeletions) {
        this.totalDeletions = totalDeletions;
    }

    public Instant getLastModifiedAt() {
        return lastModifiedAt;
    }

    public void setLastModifiedAt(Instant lastModifiedAt) {
        this.lastModifiedAt = lastModifiedAt;
    }

    public BigDecimal getHotspotScore() {
        return hotspotScore;
    }

    public void setHotspotScore(BigDecimal hotspotScore) {
        this.hotspotScore = hotspotScore;
    }

    public HotspotLevel getHotspotLevel() {
        return hotspotLevel;
    }

    public void setHotspotLevel(HotspotLevel hotspotLevel) {
        this.hotspotLevel = hotspotLevel;
    }
}
