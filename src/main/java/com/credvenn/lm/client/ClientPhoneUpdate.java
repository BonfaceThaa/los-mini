package com.credvenn.lm.client;

import com.credvenn.lm.common.domain.AuditableEntity;
import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "client_phone_updates")
public class ClientPhoneUpdate extends AuditableEntity {
    public enum State { PENDING, SUCCEEDED, FAILED }
    @Id @Column(length = 36) private String id;
    @Column(name = "tenant_id", nullable = false, length = 36) private String tenantId;
    @Column(name = "fineract_client_id", nullable = false, length = 100) private String clientId;
    @Column(nullable = false, length = 100) private String phone;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private State state;
    @PrePersist void assignId() { if (id == null) id = UUID.randomUUID().toString(); }
    public String getId() { return id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String value) { tenantId = value; }
    public String getClientId() { return clientId; }
    public void setClientId(String value) { clientId = value; }
    public String getPhone() { return phone; }
    public void setPhone(String value) { phone = value; }
    public State getState() { return state; }
    public void setState(State value) { state = value; }
}
