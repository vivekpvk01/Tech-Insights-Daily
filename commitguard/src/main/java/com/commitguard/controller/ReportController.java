package com.commitguard.controller;

import com.commitguard.report.RepositorySummary;
import com.commitguard.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/repositories/{id}")
@Tag(name = "Reports", description = "Retrieve repository summaries and consolidated JSON/CSV health reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/summary")
    @Operation(summary = "Get consolidated repository summary")
    public ResponseEntity<RepositorySummary> getSummary(@PathVariable Long id) {
        return ResponseEntity.ok(reportService.getSummary(id));
    }

    @GetMapping("/report")
    @Operation(summary = "Generate full repository health report in JSON or CSV format")
    public ResponseEntity<?> getReport(
            @PathVariable Long id,
            @RequestParam(defaultValue = "json") String format
    ) {
        if ("json".equalsIgnoreCase(format)) {
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(reportService.getReport(id));
        }
        if ("csv".equalsIgnoreCase(format)) {
            String csv = reportService.getCsvReport(id);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
            headers.setContentDisposition(ContentDisposition.attachment()
                    .filename("commitguard-report-" + id + ".csv")
                    .build());
            return ResponseEntity.ok().headers(headers).body(csv);
        }
        throw new IllegalArgumentException("Unsupported report format '" + format + "'. Supported formats: json, csv");
    }
}
