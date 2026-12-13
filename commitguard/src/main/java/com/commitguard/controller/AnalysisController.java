package com.commitguard.controller;

import com.commitguard.dto.response.AnalysisRunResponse;
import com.commitguard.dto.response.CoChangeResponse;
import com.commitguard.dto.response.CommitResponse;
import com.commitguard.dto.response.HotspotResponse;
import com.commitguard.dto.response.PagedResponse;
import com.commitguard.dto.response.RiskAssessmentResponse;
import com.commitguard.risk.RiskLevel;
import com.commitguard.service.AnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/repositories/{id}")
@Tag(name = "Analysis", description = "Analyze repository history and query hotspots, co-changes, and risks")
public class AnalysisController {

    private final AnalysisService analysisService;

    public AnalysisController(AnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    @PostMapping("/analyze")
    @Operation(summary = "Run JGit commit, hotspot, co-change, and risk analysis")
    public ResponseEntity<AnalysisRunResponse> analyzeRepository(@PathVariable Long id) {
        return ResponseEntity.ok(analysisService.analyzeRepository(id));
    }

    @GetMapping("/commits")
    @Operation(summary = "List analyzed commits (paginated)")
    public ResponseEntity<PagedResponse<CommitResponse>> getCommits(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(analysisService.getCommits(id, page, size));
    }

    @GetMapping("/hotspots")
    @Operation(summary = "Get file hotspot metrics from the latest completed analysis")
    public ResponseEntity<List<HotspotResponse>> getHotspots(@PathVariable Long id) {
        return ResponseEntity.ok(analysisService.getHotspots(id));
    }

    @GetMapping("/risks")
    @Operation(summary = "Get explainable commit risk assessments from the latest completed analysis")
    public ResponseEntity<List<RiskAssessmentResponse>> getRisks(
            @PathVariable Long id,
            @RequestParam(required = false) RiskLevel level
    ) {
        return ResponseEntity.ok(analysisService.getRisks(id, level));
    }

    @GetMapping("/co-changes")
    @Operation(summary = "Get historical file co-change relationships (Jaccard similarity)")
    public ResponseEntity<List<CoChangeResponse>> getCoChanges(@PathVariable Long id) {
        return ResponseEntity.ok(analysisService.getCoChanges(id));
    }
}
