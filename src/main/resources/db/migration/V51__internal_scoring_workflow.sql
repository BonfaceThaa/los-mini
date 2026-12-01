ALTER TABLE application_statement_analyses
    ADD COLUMN scoring_workflow_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE application_statement_analyses MODIFY COLUMN created_at TIMESTAMP(6) NOT NULL;
ALTER TABLE application_statement_analyses MODIFY COLUMN updated_at TIMESTAMP(6) NOT NULL;

-- Preserve deterministic ordering when extraction and scoring finish in the same second.
ALTER TABLE application_statement_reviews MODIFY COLUMN reviewed_at TIMESTAMP(6) NOT NULL;
ALTER TABLE application_statement_reviews MODIFY COLUMN created_at TIMESTAMP(6) NOT NULL;
ALTER TABLE application_statement_reviews MODIFY COLUMN updated_at TIMESTAMP(6) NOT NULL;

CREATE TABLE scoring_workflow_decisions (
    tenant_id VARCHAR(36) NOT NULL,
    assessment_snapshot_id VARCHAR(36) NOT NULL,
    outcome VARCHAR(20) NOT NULL,
    reason VARCHAR(100) NULL,
    created_at TIMESTAMP NOT NULL,
    PRIMARY KEY (tenant_id, assessment_snapshot_id),
    CONSTRAINT fk_scoring_workflow_snapshot FOREIGN KEY (tenant_id, assessment_snapshot_id)
        REFERENCES scoring_assessment_snapshots (tenant_id, id)
);
