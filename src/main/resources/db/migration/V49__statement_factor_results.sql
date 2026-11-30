CREATE TABLE scoring_statement_results (
    tenant_id VARCHAR(36) NOT NULL,
    assessment_snapshot_id VARCHAR(36) NOT NULL,
    result_status VARCHAR(20) NOT NULL,
    score DECIMAL(5,2) NULL,
    result_json LONGTEXT NOT NULL,
    extractor_version VARCHAR(40) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    PRIMARY KEY (tenant_id, assessment_snapshot_id),
    CONSTRAINT fk_statement_result_snapshot FOREIGN KEY (tenant_id, assessment_snapshot_id)
        REFERENCES scoring_assessment_snapshots (tenant_id, id)
);
