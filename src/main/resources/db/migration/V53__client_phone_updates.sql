CREATE TABLE client_phone_updates (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL,
    fineract_client_id VARCHAR(100) NOT NULL,
    phone VARCHAR(100) NOT NULL,
    state VARCHAR(20) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_client_phone_update_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id),
    INDEX idx_client_phone_update_queue (tenant_id, state, created_at),
    INDEX idx_client_phone_update_client (tenant_id, fineract_client_id, state)
);
