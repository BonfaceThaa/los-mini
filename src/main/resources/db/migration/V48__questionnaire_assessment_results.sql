ALTER TABLE scoring_assessment_snapshots
    ADD CONSTRAINT uq_scoring_snapshot_tenant_id UNIQUE (tenant_id, id);

CREATE TABLE scoring_questionnaire_results (
    tenant_id VARCHAR(36) NOT NULL,
    assessment_snapshot_id VARCHAR(36) NOT NULL,
    result_status VARCHAR(20) NOT NULL,
    score DECIMAL(5,2) NULL,
    result_json LONGTEXT NOT NULL,
    calculator_version VARCHAR(40) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    PRIMARY KEY (tenant_id, assessment_snapshot_id),
    CONSTRAINT fk_questionnaire_result_snapshot FOREIGN KEY (tenant_id, assessment_snapshot_id)
        REFERENCES scoring_assessment_snapshots (tenant_id, id)
);
