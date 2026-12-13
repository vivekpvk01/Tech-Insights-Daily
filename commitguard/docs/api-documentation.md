# CommitGuard REST API Reference

Base URL: `http://localhost:8080/api/repositories`  
Interactive OpenAPI / Swagger UI: `http://localhost:8080/swagger-ui.html`  
OpenAPI JSON Spec: `http://localhost:8080/v3/api-docs`

---

## Endpoints Overview

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/repositories` | Register a local Git repository |
| `GET` | `/api/repositories` | List all registered repositories |
| `GET` | `/api/repositories/{id}` | Get repository metadata and latest run info |
| `DELETE` | `/api/repositories/{id}` | Unregister repository (does not delete disk files) |
| `POST` | `/api/repositories/{id}/analyze` | Run commit, hotspot, co-change, and risk analysis |
| `GET` | `/api/repositories/{id}/summary` | Get consolidated repository summary |
| `GET` | `/api/repositories/{id}/commits` | List analyzed commits (paginated) |
| `GET` | `/api/repositories/{id}/hotspots` | List file hotspot results ordered by score |
| `GET` | `/api/repositories/{id}/risks` | List commit risk assessments (optional `level` filter) |
| `GET` | `/api/repositories/{id}/co-changes` | List historical co-change relationships |
| `GET` | `/api/repositories/{id}/report` | Download full report (`format=json` or `format=csv`) |

---

## Detailed Endpoints

### 1. Register Repository
`POST /api/repositories`

**Request Body**
```json
{
  "name": "MyApplication",
  "localPath": "D:/Projects/MyApplication"
}
```
(`name` is optional; if omitted, the canonical directory name is used.)

**Response (`201 Created`)**
```json
{
  "id": 1,
  "name": "MyApplication",
  "localPath": "D:/Projects/MyApplication",
  "defaultBranch": "main",
  "status": "REGISTERED",
  "message": "Repository registered successfully",
  "createdAt": "2026-12-13T12:00:00Z",
  "lastAnalyzedAt": null
}
```

**Error Responses**
- `400 Bad Request`: Missing/invalid path, path outside `commitguard.analysis.allowed-base-paths`, or directory is not a Git repository.
- `409 Conflict`: Repository canonical path or name is already registered.

---

### 2. List & Retrieve Repositories
- `GET /api/repositories` (`200 OK`) — returns array of repository metadata objects.
- `GET /api/repositories/{id}` (`200 OK`) — returns single repository metadata object, or `404 Not Found`.

---

### 3. Delete Repository Registration
`DELETE /api/repositories/{id}`

Removes the repository record and associated analysis history from PostgreSQL without touching files on disk.

**Response (`200 OK`)**
```json
{
  "id": 1,
  "status": "DELETED",
  "message": "Repository registration removed successfully; local Git files were not modified"
}
```

---

### 4. Trigger Analysis
`POST /api/repositories/{id}/analyze`

Runs JGit commit extraction, diff calculation, hotspot detection, co-change similarity, and risk scoring synchronously and persists results under a traceable `analysis_run`.

**Response (`200 OK`)**
```json
{
  "repositoryId": 1,
  "analysisRunId": 1,
  "status": "COMPLETED",
  "commitsAnalyzed": 120,
  "hotspotsDetected": 8,
  "highRiskCommits": 5,
  "startedAt": "2026-12-13T12:01:00Z",
  "completedAt": "2026-12-13T12:01:02Z"
}
```

---

### 5. Query Analysis Results
- `GET /api/repositories/{id}/summary` — high-level repository overview, contributor counts, hotspot counts, and risk distribution from the latest completed run.
- `GET /api/repositories/{id}/commits?page=0&size=20` — Spring Data paginated commit history sorted newest-first.
- `GET /api/repositories/{id}/hotspots` — file hotspot metrics sorted descending by `hotspotScore`.
- `GET /api/repositories/{id}/risks?level=HIGH` — commit risk assessments ordered descending by `riskScore` (`level` optional: `LOW`, `MEDIUM`, `HIGH`).
- `GET /api/repositories/{id}/co-changes` — file pairs exceeding minimum support and Jaccard similarity thresholds.

---

### 6. Full Repository Health Report
`GET /api/repositories/{id}/report?format=json`  
`GET /api/repositories/{id}/report?format=csv`

- `format=json` (default): returns full `ReportDTO` (`Content-Type: application/json`) including repository info, contributor stats, top hotspots, high-risk commits, risk distribution, critical file modifications, co-change pairs, and review recommendations.
- `format=csv`: returns downloadable CSV report (`Content-Type: text/csv; charset=utf-8`, `Content-Disposition: attachment; filename="commitguard-report-{id}.csv"`).

---

## Error Envelope Format

All error responses share a consistent JSON envelope (`ApiErrorResponse`):
```json
{
  "timestamp": "2026-12-13T12:05:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Repository path is outside the allowed base directories: ...",
  "path": "/api/repositories",
  "validationErrors": null
}
```
