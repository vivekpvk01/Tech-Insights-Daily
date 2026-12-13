# CommitGuard — Java Implementation

**CommitGuard** is a Java 21 / Spring Boot 3 application that analyzes local Git repositories using Eclipse JGit to extract commit history, identify file hotspots, detect historical co-change coupling, calculate explainable commit review-priority risk scores, persist run history in PostgreSQL, and expose JSON/CSV health reports via REST APIs.

> **Important Positioning:** CommitGuard is a deterministic heuristic repository intelligence tool. Risk scores prioritize manual code review effort and do **not** claim to predict software defect probability.

---

## Architecture & Package Layout

```text
com.commitguard
├── CommitGuardApplication.java        # Spring Boot entry point
├── config/
│   ├── AnalysisConfig.java            # Path allow-lists, commit limits, hotspot/co-change settings
│   └── OpenApiConfig.java             # Springdoc OpenAPI / Swagger UI metadata
├── controller/                        # Thin REST controllers (/api/repositories/...)
├── service/                           # Validation, repository CRUD, analysis orchestration, reports
├── analyzer/                          # JGit traversal, diffs, hotspot detection, Jaccard co-change
├── risk/                              # 5-factor explainable heuristic risk scorer
├── entity/                            # JPA entities mapped to 6 PostgreSQL tables
├── repository/                        # Spring Data JPA interfaces
├── dto/                               # Request & response DTOs
├── report/                            # Consolidated report builder (JSON & CSV)
└── exception/                         # Global REST exception handling
```

See also:
- [Architecture & Sequence Diagrams](docs/architecture.md)
- [Risk Scoring & Analytical Formulas](docs/risk-scoring.md)
- [REST API Reference](docs/api-documentation.md)

---

## Prerequisites

- **Java 21** (JDK 21)
- **Maven 3.9+**
- **PostgreSQL 14+** (for running the server in production/local dev)
  - *Note:* Automated integration tests use `io.zonky.test:embedded-postgres` so `mvn test` runs against a real PostgreSQL engine and Flyway migrations with zero external database setup.

---

## PostgreSQL Setup

1. Create a database and user in PostgreSQL:
```sql
CREATE USER commitguard WITH PASSWORD 'change_me_local_password';
CREATE DATABASE commitguard OWNER commitguard;
```

2. Copy `.env.example` to `.env` (or export environment variables in your shell):
```powershell
Copy-Item .env.example .env
```

3. Configure environment variables before starting:
```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/commitguard"
$env:DB_USERNAME = "commitguard"
$env:DB_PASSWORD = "change_me_local_password"
$env:COMMITGUARD_ALLOWED_PATHS = "D:/Projects"
```

> **Security Requirement:** `commitguard.analysis.allowed-base-paths` (`COMMITGUARD_ALLOWED_PATHS`) acts as a strict allow-list. CommitGuard rejects repository registrations outside configured canonical parent paths.

Flyway automatically runs [V1__init_schema.sql](src/main/resources/db/migration/V1__init_schema.sql) on startup to create the six tables:
1. `repositories`
2. `analysis_runs`
3. `commits`
4. `commit_files`
5. `file_metrics`
6. `risk_assessments`

---

## How to Run

From inside the `commitguard/` directory:

```bash
mvn spring-boot:run
```

Or build and run the executable JAR:

```bash
mvn clean package
java -jar target/commitguard-1.0.0.jar
```

Once running:
- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **OpenAPI Spec:** `http://localhost:8080/v3/api-docs`

---

## How to Test

Run the full unit and integration test suite:

```bash
mvn test
```

Tests verify:
- Path validation & directory-traversal protection (`GitRepositoryValidatorTest`)
- Real JGit commit traversal, initial commits, deletes, renames, binary exclusion (`CommitAnalyzerTest`, `DiffAnalyzerTest`)
- Weighted hotspot calculation & vendor path exclusion (`HotspotAnalyzerTest`)
- Boundary risk scores (`0`, `39`, `40`, `69`, `70`, `100`, and out-of-range clamping/rejection) (`RiskScorerTest`)
- Jaccard co-change similarity & support thresholds (`CoChangeAnalyzerTest`)
- JSON/CSV report generation (`ReportGeneratorTest`)
- Full end-to-end API + JGit + Flyway + PostgreSQL persistence workflow (`CommitGuardIntegrationTest`)

---

## Example Workflow (cURL)

```bash
# 1. Register a local Git repository
curl -X POST http://localhost:8080/api/repositories \
  -H "Content-Type: application/json" \
  -d '{"name":"SampleApp","localPath":"D:/Projects/SampleApp"}'

# 2. Run repository analysis
curl -X POST http://localhost:8080/api/repositories/1/analyze

# 3. Fetch top hotspots and high-risk commits
curl http://localhost:8080/api/repositories/1/hotspots
curl "http://localhost:8080/api/repositories/1/risks?level=HIGH"

# 4. Export full repository health report (JSON or CSV)
curl http://localhost:8080/api/repositories/1/report?format=json
curl -o report.csv "http://localhost:8080/api/repositories/1/report?format=csv"
```

---

## Known Limitations (MVP Scope)

- Analyzes local Git repository directories only (no remote GitHub cloning in MVP).
- Runs synchronous analysis per request, bounded by `commitguard.analysis.max-commits` (default `1000`).
- Excludes merge commits by default (`commitguard.analysis.include-merge-commits=false`) to prevent double-counting branch changes.
- Generates JSON and CSV reports; PDF export is left as a future enhancement.
