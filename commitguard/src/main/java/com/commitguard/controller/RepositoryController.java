package com.commitguard.controller;

import com.commitguard.dto.request.RegisterRepositoryRequest;
import com.commitguard.dto.response.DeleteRepositoryResponse;
import com.commitguard.dto.response.RepositoryResponse;
import com.commitguard.service.RepositoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/repositories")
@Tag(name = "Repositories", description = "Register and manage local Git repositories")
public class RepositoryController {

    private final RepositoryService repositoryService;

    public RepositoryController(RepositoryService repositoryService) {
        this.repositoryService = repositoryService;
    }

    @PostMapping
    @Operation(summary = "Register a local Git repository")
    public ResponseEntity<RepositoryResponse> registerRepository(@Valid @RequestBody RegisterRepositoryRequest request) {
        RepositoryResponse response = repositoryService.registerRepository(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @Operation(summary = "List registered repositories")
    public ResponseEntity<List<RepositoryResponse>> listRepositories() {
        return ResponseEntity.ok(repositoryService.listRepositories());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get registered repository details")
    public ResponseEntity<RepositoryResponse> getRepository(@PathVariable Long id) {
        return ResponseEntity.ok(repositoryService.getRepository(id));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Remove a repository registration without deleting local files")
    public ResponseEntity<DeleteRepositoryResponse> deleteRepository(@PathVariable Long id) {
        return ResponseEntity.ok(repositoryService.deleteRepository(id));
    }
}
