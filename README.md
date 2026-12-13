# CommitGuard

**Intelligent Git Repository Quality & Risk Analyzer**

CommitGuard is a Java 21 / Spring Boot 3 software engineering intelligence tool that connects to local Git repositories via Eclipse JGit, extracts commit and diff histories, detects high-churn file hotspots, discovers historical co-change relationships using Jaccard similarity, computes transparent 0–100 commit review-priority risk scores, persists analysis runs in PostgreSQL, and serves actionable JSON and CSV repository health reports through REST APIs.

> **Important Positioning:** CommitGuard is a heuristic-based repository intelligence tool. Its risk scores act as explainable **code-review priority indicators** rather than defect-probability predictions.

---

## Problem Statement

Traditional `git log` history records what changed, but leaves reviewers answering five critical questions manually:
1. **Which commits deserve the most manual code-review attention?**
2. **Which files are modified most frequently across contributors?**
3. **Where is recent development activity concentrated?**
4. **Which files historically change together (hidden coupling)?**
5. **What does the repository's overall change-risk profile look like?**

CommitGuard adds an explainable analytical layer on top of Git history to answer all five questions consistently.

---

## Key Features

- **Secure Local Repository Registry:** Validates canonical paths against configured allow-listed directories, prevents directory traversal, extracts branch metadata, prevents duplicates, and unregisters safely without deleting local files.
- **JGit History & Diff Extraction:** Traverses commits with `RevWalk` and `DiffFormatter`, detecting additions, modifications, deletions, and renames while handling initial commits, missing shallow parents, merge-commit policy, and binary-file line exclusion.
- **File Hotspot Detection:** Scores files on a `0–100` scale using `H = 0.5F + 0.3R + 0.2C` (normalized total frequency, recent frequency, and unique contributor count) while excluding configured vendor/build directories and retaining deleted-file history.
- **Explainable 5-Factor Risk Scoring:** Scores every commit (`0–100`) across bounded factors—Change Size (`25`), Hotspot Involvement (`25`), Critical File Modifications (`20`), Related Co-Change Files (`15`), and Recent Modification Frequency (`15`)—storing full factor breakdowns and human-readable reasons.
- **Co-Change Coupling Detection:** Computes Jaccard similarity `J(A, B) = |A ∩ B| / |A ∪ B|` with minimum file-frequency, support, similarity, and bulk-commit guards.
- **Traceable PostgreSQL Persistence:** Persists repositories, analysis runs, commits, commit files, hotspot file metrics, and JSONB risk assessments with Flyway migrations, preserving previous completed runs if a new run fails.
- **Consolidated Reporting & Swagger UI:** Exposes 11 REST endpoints, paginated commit listings, OpenAPI/Swagger UI documentation, and JSON/CSV health reports.

---

## Technology Stack

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 3.3.8 (Web, Data JPA, Validation) |
| Git Analysis | Eclipse JGit 6.10 |
| Database & Migrations | PostgreSQL + Hibernate (`JSONB`) + Flyway |
| API Documentation | Springdoc OpenAPI / Swagger UI |
| Build & Testing | Maven, JUnit 5, Mockito, MockMvc, Embedded PostgreSQL |

---

## System Architecture

```mermaid
flowchart LR
    API["REST Controllers (Swagger / Postman)"] --> Services["Service & Validation Layer"]
    Services --> JGit["JGit Commit & Diff Analyzer"]
    JGit --> Hotspot["Hotspot Analyzer (0.5F + 0.3R + 0.2C)"]
    JGit --> CoChange["Co-Change Analyzer (Jaccard)"]
    Hotspot --> Risk["Explainable Risk Scorer (0-100)"]
    CoChange --> Risk
    Risk --> Persistence["Spring Data JPA + Flyway"]
    Persistence --> DB[("PostgreSQL (6 Tables)")]
    Services --> Reports["Report Generator (JSON / CSV)"]
```

---

## Project Structure

```text
Tech-Insights-Daily/
├── README.md
├── .gitignore
└── commitguard/
    ├── pom.xml
    ├── README.md
    ├── .env.example
    ├── docs/
    │   ├── architecture.md
    │   ├── api-documentation.md
    │   └── risk-scoring.md
    └── src/
        ├── main/
        │   ├── java/com/commitguard/
        │   │   ├── CommitGuardApplication.java
        │   │   ├── config/
        │   │   ├── controller/
        │   │   ├── service/
        │   │   ├── analyzer/
        │   │   ├── risk/
        │   │   ├── entity/
        │   │   ├── repository/
        │   │   ├── dto/
        │   │   ├── report/
        │   │   └── exception/
        │   └── resources/
        │       ├── application.properties
        │       └── db/migration/V1__init_schema.sql
        └── test/
            └── java/com/commitguard/
                ├── analyzer/
                ├── risk/
                ├── service/
                ├── report/
                └── integration/
```

---

## Quick Start

### 1. Configure PostgreSQL
```sql
CREATE USER commitguard WITH PASSWORD 'change_me_local_password';
CREATE DATABASE commitguard OWNER commitguard;
```

### 2. Set Environment Variables
```powershell
cd commitguard
Copy-Item .env.example .env
$env:DB_URL = "jdbc:postgresql://localhost:5432/commitguard"
$env:DB_USERNAME = "commitguard"
$env:DB_PASSWORD = "change_me_local_password"
$env:COMMITGUARD_ALLOWED_PATHS = "D:/Projects"
```

### 3. Build, Test, and Run
```bash
mvn test
mvn spring-boot:run
```

Open Swagger UI at `http://localhost:8080/swagger-ui.html`.

---

## Sample API Requests & Report Output

```bash
# Register repository
curl -X POST http://localhost:8080/api/repositories \
  -H "Content-Type: application/json" \
  -d '{"name":"MyApplication","localPath":"D:/Projects/MyApplication"}'

# Trigger analysis
curl -X POST http://localhost:8080/api/repositories/1/analyze

# Retrieve risk assessments & full JSON/CSV report
curl http://localhost:8080/api/repositories/1/risks
curl http://localhost:8080/api/repositories/1/report?format=json
curl "http://localhost:8080/api/repositories/1/report?format=csv"
```

Sample commit risk output:
```json
{
  "commitHash": "a81f32c...",
  "riskScore": 82,
  "riskLevel": "HIGH",
  "factorBreakdown": {
    "changeSize": 20,
    "hotspotInvolvement": 25,
    "criticalFiles": 15,
    "relatedFiles": 10,
    "recentActivity": 12
  },
  "recommendation": "Prioritize manual code review; inspect hotspot, critical-file, and co-change impacts closely."
}
```

---

## Documentation

- [CommitGuard Detailed Setup & Developer Guide](commitguard/README.md)
- [Architecture & Database Design](commitguard/docs/architecture.md)
- [Risk Scoring Methodology](commitguard/docs/risk-scoring.md)
- [REST API Documentation](commitguard/docs/api-documentation.md)
