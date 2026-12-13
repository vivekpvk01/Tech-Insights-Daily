-- CommitGuard PostgreSQL Schema (V1)

CREATE TABLE repositories (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    local_path TEXT NOT NULL,
    default_branch VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    last_analyzed_at TIMESTAMP,
    CONSTRAINT uq_repositories_local_path UNIQUE (local_path)
);

CREATE TABLE analysis_runs (
    id BIGSERIAL PRIMARY KEY,
    repository_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL,
    start_time TIMESTAMP NOT NULL,
    end_time TIMESTAMP,
    commits_analyzed INTEGER,
    error_message TEXT,
    CONSTRAINT fk_analysis_runs_repository
        FOREIGN KEY (repository_id) REFERENCES repositories (id) ON DELETE CASCADE
);

CREATE INDEX idx_analysis_runs_repo_status
    ON analysis_runs (repository_id, status, id DESC);

CREATE TABLE commits (
    id BIGSERIAL PRIMARY KEY,
    repository_id BIGINT NOT NULL,
    commit_hash VARCHAR(64) NOT NULL,
    author VARCHAR(255) NOT NULL,
    author_email VARCHAR(255),
    message TEXT,
    committed_at TIMESTAMP NOT NULL,
    insertions INTEGER NOT NULL,
    deletions INTEGER NOT NULL,
    files_changed INTEGER NOT NULL,
    CONSTRAINT fk_commits_repository
        FOREIGN KEY (repository_id) REFERENCES repositories (id) ON DELETE CASCADE,
    CONSTRAINT uq_commits_repository_hash
        UNIQUE (repository_id, commit_hash)
);

CREATE INDEX idx_commits_repository_id ON commits (repository_id);
CREATE INDEX idx_commits_commit_hash ON commits (commit_hash);
CREATE INDEX idx_commits_repo_committed_at ON commits (repository_id, committed_at DESC);

CREATE TABLE commit_files (
    id BIGSERIAL PRIMARY KEY,
    commit_id BIGINT NOT NULL,
    file_path TEXT NOT NULL,
    change_type VARCHAR(30) NOT NULL,
    insertions INTEGER NOT NULL,
    deletions INTEGER NOT NULL,
    CONSTRAINT fk_commit_files_commit
        FOREIGN KEY (commit_id) REFERENCES commits (id) ON DELETE CASCADE
);

CREATE INDEX idx_commit_files_commit_id ON commit_files (commit_id);

CREATE TABLE file_metrics (
    id BIGSERIAL PRIMARY KEY,
    analysis_run_id BIGINT NOT NULL,
    file_path TEXT NOT NULL,
    change_count INTEGER NOT NULL,
    recent_change_count INTEGER NOT NULL,
    contributor_count INTEGER NOT NULL,
    total_insertions INTEGER NOT NULL DEFAULT 0,
    total_deletions INTEGER NOT NULL DEFAULT 0,
    last_modified_at TIMESTAMP,
    hotspot_score NUMERIC(6, 2) NOT NULL,
    hotspot_level VARCHAR(20) NOT NULL,
    CONSTRAINT fk_file_metrics_analysis_run
        FOREIGN KEY (analysis_run_id) REFERENCES analysis_runs (id) ON DELETE CASCADE
);

CREATE INDEX idx_file_metrics_run_score
    ON file_metrics (analysis_run_id, hotspot_score DESC);

CREATE TABLE risk_assessments (
    id BIGSERIAL PRIMARY KEY,
    analysis_run_id BIGINT NOT NULL,
    commit_id BIGINT NOT NULL,
    risk_score INTEGER NOT NULL,
    risk_level VARCHAR(20) NOT NULL,
    factor_details JSONB NOT NULL,
    assessed_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_risk_assessments_analysis_run
        FOREIGN KEY (analysis_run_id) REFERENCES analysis_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_risk_assessments_commit
        FOREIGN KEY (commit_id) REFERENCES commits (id) ON DELETE CASCADE
);

CREATE INDEX idx_risk_assessments_run_score
    ON risk_assessments (analysis_run_id, risk_score DESC);
CREATE INDEX idx_risk_assessments_commit_id
    ON risk_assessments (commit_id);
