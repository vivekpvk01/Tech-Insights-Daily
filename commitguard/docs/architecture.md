# CommitGuard Architecture

CommitGuard follows a clean layered Java / Spring Boot architecture separating REST transport, application orchestration, Git history extraction, heuristic analytics, and PostgreSQL persistence.

## 1. System Component Architecture

```mermaid
flowchart TD
    Client["API Consumers (Swagger UI / Postman / CLI)"] --> Controllers
    subgraph WebLayer["Controller Layer"]
        Controllers["RepositoryController · AnalysisController · ReportController"]
    end
    subgraph ServiceLayer["Service & Orchestration Layer"]
        RepoService["RepositoryService + GitRepositoryValidator"]
        AnalysisService["AnalysisService (Transactional Run Lifecycle)"]
        ReportService["ReportService + ReportGenerator"]
    end
    subgraph EngineLayer["Git & Intelligence Engine"]
        GitAnalyzer["GitRepositoryAnalyzer + CommitAnalyzer + DiffAnalyzer"]
        Hotspot["HotspotAnalyzer"]
        CoChange["CoChangeAnalyzer"]
        Risk["RiskScorer + RiskRuleConfig"]
    end
    subgraph DataLayer["Persistence Layer"]
        JPA["Spring Data JPA Repositories + Flyway"]
        PG[("PostgreSQL 6-Table Schema")]
    end

    Controllers --> RepoService
    Controllers --> AnalysisService
    Controllers --> ReportService
    RepoService --> JPA
    AnalysisService --> GitAnalyzer
    AnalysisService --> Hotspot
    AnalysisService --> CoChange
    AnalysisService --> Risk
    AnalysisService --> JPA
    ReportService --> JPA
    ReportService --> CoChange
    JPA --> PG
```

## 2. End-to-End Analysis Execution Flow

```mermaid
sequenceDiagram
    actor User
    participant API as AnalysisController
    participant Svc as AnalysisService
    participant Val as GitRepositoryValidator
    participant JGit as GitRepositoryAnalyzer
    participant Eng as Hotspot / CoChange / RiskScorer
    participant DB as PostgreSQL

    User->>API: POST /api/repositories/{id}/analyze
    API->>Svc: analyzeRepository(id)
    Svc->>DB: Load repository + create RUNNING analysis_run
    Svc->>Val: Re-validate canonical path within allowed roots
    Svc->>JGit: Open repo, RevWalk commits, DiffFormatter edits
    JGit-->>Svc: Normalized CommitMetadata list
    Svc->>Eng: Compute HotspotResult list
    Svc->>Eng: Compute CoChangeResult (Jaccard similarity)
    Svc->>Eng: Compute explainable RiskAssessment list
    alt Analysis succeeds
        Svc->>DB: Persist commits, commit_files, file_metrics, risk_assessments
        Svc->>DB: Mark analysis_run COMPLETED & update last_analyzed_at
        Svc-->>API: AnalysisRunResponse (COMPLETED)
    else Analysis fails
        Svc->>DB: Mark analysis_run FAILED (prior COMPLETED runs preserved)
        Svc-->>API: 500 AnalysisExecutionException
    end
```

## 3. PostgreSQL Entity-Relationship Model

```mermaid
erDiagram
    repositories ||--o{ analysis_runs : "has many"
    repositories ||--o{ commits : "tracks"
    commits ||--o{ commit_files : "contains"
    analysis_runs ||--o{ file_metrics : "produces"
    analysis_runs ||--o{ risk_assessments : "produces"
    commits ||--o{ risk_assessments : "scored in"

    repositories {
        bigint id PK
        varchar name
        text local_path UK
        varchar default_branch
        timestamp created_at
        timestamp last_analyzed_at
    }
    analysis_runs {
        bigint id PK
        bigint repository_id FK
        varchar status
        timestamp start_time
        timestamp end_time
        integer commits_analyzed
        text error_message
    }
    commits {
        bigint id PK
        bigint repository_id FK
        varchar commit_hash
        varchar author
        varchar author_email
        text message
        timestamp committed_at
        integer insertions
        integer deletions
        integer files_changed
    }
    commit_files {
        bigint id PK
        bigint commit_id FK
        text file_path
        varchar change_type
        integer insertions
        integer deletions
    }
    file_metrics {
        bigint id PK
        bigint analysis_run_id FK
        text file_path
        integer change_count
        integer recent_change_count
        integer contributor_count
        integer total_insertions
        integer total_deletions
        timestamp last_modified_at
        numeric hotspot_score
        varchar hotspot_level
    }
    risk_assessments {
        bigint id PK
        bigint analysis_run_id FK
        bigint commit_id FK
        integer risk_score
        varchar risk_level
        jsonb factor_details
        timestamp assessed_at
    }
```

## 4. Key Architectural & Security Decisions

- **Canonical Path Allow-Listing:** `GitRepositoryValidator` resolves canonical paths via `Path.toRealPath()` and verifies containment inside `commitguard.analysis.allowed-base-paths` before calling JGit, preventing directory traversal and arbitrary filesystem probing.
- **Non-Destructive Registration Deletion:** Deleting a repository registration via `DELETE /api/repositories/{id}` removes database records via cascade without touching files on disk.
- **Deterministic Merge-Commit & Binary Handling:** Merge commits are excluded by default (`commitguard.analysis.include-merge-commits=false`) to prevent double-counting branch changes, and binary files are excluded from line-count calculations.
- **Transactional Isolation of Analysis Runs:** Creating the `RUNNING` row, performing read-only Git analysis, and committing `COMPLETED` results happen in separate transaction boundaries so failed runs are recorded as `FAILED` without corrupting or deleting prior completed runs.
