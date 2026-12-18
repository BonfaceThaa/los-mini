package com.credvenn.lm.client;

import com.credvenn.lm.fineract.FineractGateway;
import com.credvenn.lm.tenant.TenantService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClientPhoneUpdateProcessor {
    private static final Logger log = LoggerFactory.getLogger(ClientPhoneUpdateProcessor.class);
    private final ClientPhoneUpdateRepository updates;
    private final ClientRecordRepository clients;
    private final TenantService tenants;
    private final FineractGateway gateway;
    public ClientPhoneUpdateProcessor(ClientPhoneUpdateRepository updates, ClientRecordRepository clients,
            TenantService tenants, FineractGateway gateway) {
        this.updates = updates; this.clients = clients; this.tenants = tenants; this.gateway = gateway;
    }
    @Transactional
    public void process(String tenantId, String clientId, String id) {
        // The client lock serializes submission and processing across application instances.
        var client = clients.findForUpdateByTenantIdAndFineractClientId(tenantId, clientId).orElseThrow();
        var update = updates.findForUpdateByTenantIdAndClientIdAndId(tenantId, clientId, id).orElseThrow();
        if (update.getState() != ClientPhoneUpdate.State.PENDING) return;
        try {
            gateway.updateClientPhone(tenants.getRequiredTenant(tenantId), clientId, update.getPhone());
        } catch (RuntimeException ex) {
            log.error("Fineract client phone update failed tenantId={} operationId={}", tenantId, id, ex);
            update.setState(ClientPhoneUpdate.State.FAILED);
            return;
        }
        client.setMobileNo(update.getPhone());
        update.setState(ClientPhoneUpdate.State.SUCCEEDED);
    }
}
