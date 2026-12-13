# CommitGuard Risk Scoring & Analytical Methodology

> **Positioning:** CommitGuard is a heuristic-based repository intelligence tool. Its risk scores are **explainable review-priority indicators** designed to help engineers prioritize manual code-review attention—they do **not** predict software defect probability.

---

## 1. File Hotspot Detection (`HotspotAnalyzer`)

A **hotspot** is a file that experiences concentrated change activity across multiple revisions and contributors.

For each non-excluded repository file path (including files deleted in later revisions so historical churn is preserved), CommitGuard computes:
- `changeCount`: distinct commits modifying the file.
- `recentChangeCount`: distinct commits modifying the file within `commitguard.analysis.recent-window-days` (default `30` days).
- `contributorCount`: distinct normalized contributor emails (or names if email is blank).
- `totalInsertions` / `totalDeletions`: cumulative text-diff line churn (excluding binary files).

Each metric is min-max scaled against the repository maximum to a `0–100` range:

$$F = \frac{\text{changeCount}}{\max(\text{changeCount})} \times 100, \quad R = \frac{\text{recentChangeCount}}{\max(\text{recentChangeCount})} \times 100, \quad C = \frac{\text{contributorCount}}{\max(\text{contributorCount})} \times 100$$

(If $\max(\text{recentChangeCount}) = 0$, then $R = 0$.)

The weighted hotspot score is:

$$H = 0.5F + 0.3R + 0.2C \quad \in [0, 100]$$

| Score Range | Classification (`HotspotLevel`) |
|---|---|
| `0.00 – 39.99` | `LOW` |
| `40.00 – 69.99` | `MEDIUM` |
| `70.00 – 100.00` | `HIGH` |

Generated and vendor paths configured via `commitguard.analysis.excluded-path-prefixes` (such as `node_modules/`, `target/`, `build/`, `dist/`, `vendor/`) are excluded from hotspot scoring.

---

## 2. Historical Co-Change Analysis (`CoChangeAnalyzer`)

Co-change coupling identifies pairs of files that historically tend to be modified in the same commits, computed via **Jaccard similarity**:

$$J(A, B) = \frac{|A \cap B|}{|A \cup B|} = \frac{|A \cap B|}{|A| + |B| - |A \cap B|}$$

where $A$ and $B$ are the sets of commits modifying file $A$ and file $B$.

To avoid $O(N^2)$ pair explosion and incidental coupling noise on large repositories:
1. Commits touching more than `co-change-max-files-per-commit` files (default `50`) are skipped as bulk/formatting commits.
2. Only files appearing in at least `co-change-min-file-commits` commits (default `2`) participate in pair evaluation.
3. Pairs must satisfy `coChangeCount >= co-change-min-support` (default `2`) and `jaccardSimilarity >= co-change-min-jaccard` (default `0.25`).
4. Results are sorted descending by Jaccard similarity and capped at `co-change-max-results` (default `50`).

---

## 3. Commit Risk Scoring Engine (`RiskScorer`)

Every analyzed commit receives a bounded score `Risk ∈ [0, 100]` composed of five deterministic factors:

$$\text{Risk} = A + B + C + D + E$$

| Factor | Enum Key | Maximum Points |
|---|---|---:|
| **A. Change size** | `CHANGE_SIZE` | `25` |
| **B. Hotspot involvement** | `HOTSPOT_INVOLVEMENT` | `25` |
| **C. Critical file modifications** | `CRITICAL_FILES` | `20` |
| **D. Related file changes** | `RELATED_FILES` | `15` |
| **E. Recent modification frequency** | `RECENT_ACTIVITY` | `15` |
| **Total** | | **`100`** |

### Factor A: Change Size (0–25)
Based on total text lines changed (`insertions + deletions`):

| Total Changed Lines | Score |
|---|---:|
| `0` (empty / binary / metadata-only) | `0` |
| `1 – 49` | `2` |
| `50 – 200` | `8` |
| `201 – 500` | `15` |
| `501 – 1000` | `20` |
| `> 1000` | `25` |

### Factor B: Hotspot Involvement (0–25)
For the non-excluded files modified by the commit, each `HIGH` hotspot contributes weight `1.0` and each `MEDIUM` hotspot contributes `0.4`:

$$\text{ratio} = \min\left(1.0,\ \frac{1.0 \cdot N_{\text{HIGH}} + 0.4 \cdot N_{\text{MEDIUM}}}{N_{\text{files}}}\right), \quad B = \text{round}(\text{ratio} \times 25)$$

### Factor C: Critical File Modifications (0–20)
Paths matched against `commitguard.risk.critical-file-patterns` (e.g., `application.properties`, `application.yml`, `pom.xml`, `build.gradle`, `*security*`, `*authconfig*`, `*authfilter*`, `*oauth*`, `*jwt*`, `db/migration/*`, `*.sql`, `Dockerfile`) are weighted by category:
- Security, authentication, migration, or SQL files: **10 points** per file.
- General build, runtime configuration, or container files: **8 points** per file.

Summed across unique critical files in the commit and capped at **20 points**.

### Factor D: Related File Changes (0–15)
Counts pairs of non-excluded files modified together in the commit that also appear in the repository's detected co-change relationships:

$$D = \min\left(15,\ \min(10,\ \text{coupledPairs} \times 4) + \text{round}(\max(\text{Jaccard}) \times 5)\right)$$

If fewer than two non-excluded files are changed or zero coupled pairs appear together, $D = 0$.

### Factor E: Recent Modification Frequency (0–15)
Takes the maximum `recentChangeCount` within the configured window across all non-excluded files touched by the commit:

| Max Recent Changes | Score |
|---|---:|
| `0 – 1` | `0` |
| `2` | `4` |
| `3 – 4` | `8` |
| `5 – 7` | `12` |
| `>= 8` | `15` |

---

## 4. Risk Level Classification & Explainability

| Total Score | Risk Level | Review Recommendation |
|---|---|---|
| `0 – 39` | `LOW` | Routine review sufficient; low structural and churn risk signals. |
| `40 – 69` | `MEDIUM` | Standard peer review recommended; verify affected hotspots or configuration changes. |
| `70 – 100` | `HIGH` | Prioritize manual code review; inspect hotspot, critical-file, and co-change impacts closely. |

Every `RiskAssessment` stores and exposes:
- The integer `riskScore` and `RiskLevel`.
- All five individual factor scores in `factor_details` (`JSONB` in PostgreSQL).
- A structured `RiskExplanation` with human-readable bullet reasons explaining exactly why the score was assigned.
