package com.credvenn.lm.client;

import com.credvenn.lm.tenant.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ClientPhoneUpdateScheduler {
    private static final Logger log = LoggerFactory.getLogger(ClientPhoneUpdateScheduler.class);
    private final TenantRepository tenants;
    private final ClientPhoneUpdateRepository updates;
    private final ClientPhoneUpdateProcessor processor;
    public ClientPhoneUpdateScheduler(TenantRepository tenants, ClientPhoneUpdateRepository updates, ClientPhoneUpdateProcessor processor) {
        this.tenants = tenants; this.updates = updates; this.processor = processor;
    }
    @Scheduled(fixedDelayString = "${app.clients.phone-update-poll-ms:5000}")
    public void processPending() {
        for (var tenant : tenants.findAll()) {
            if (!tenant.isActive()) continue;
            for (var update : updates.findTop20ByTenantIdAndStateOrderByCreatedAtAsc(tenant.getId(), ClientPhoneUpdate.State.PENDING)) {
                try { processor.process(tenant.getId(), update.getClientId(), update.getId()); }
                catch (RuntimeException ex) { log.error("Client phone update processing failed operationId={}", update.getId(), ex); }
            }
        }
    }
}
