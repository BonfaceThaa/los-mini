CREATE TABLE scoring_combined_results (
    tenant_id VARCHAR(36) NOT NULL,
    assessment_snapshot_id VARCHAR(36) NOT NULL,
    result_status VARCHAR(20) NOT NULL,
    statement_score DECIMAL(5,2) NULL,
    questionnaire_score DECIMAL(5,2) NULL,
    unrounded_score DECIMAL(12,6) NULL,
    credit_score INT NULL,
    risk_tier VARCHAR(30) NULL,
    recommendation VARCHAR(20) NOT NULL,
    result_json LONGTEXT NOT NULL,
    calculator_version VARCHAR(40) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    PRIMARY KEY (tenant_id, assessment_snapshot_id),
    CONSTRAINT fk_combined_result_snapshot FOREIGN KEY (tenant_id, assessment_snapshot_id)
        REFERENCES scoring_assessment_snapshots (tenant_id, id)
);
