CREATE INDEX idx_app_tenant_phone ON loan_request_applications (tenant_id, phone_number);
CREATE INDEX idx_app_tenant_national_id ON loan_request_applications (tenant_id, national_id);
