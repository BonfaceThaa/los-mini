package com.credvenn.lm.client;

import com.credvenn.lm.common.exception.ConflictException;
import com.credvenn.lm.common.exception.NotFoundException;
import com.credvenn.lm.security.CurrentActorService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClientPhoneUpdateService {
    public record UpdateRequest(@NotBlank @Size(max = 100) String phone) { }
    public record UpdateStatus(String id, String clientId, ClientPhoneUpdate.State status) { }
    private final CurrentActorService actor;
    private final ClientRecordRepository clients;
    private final ClientPhoneUpdateRepository updates;

    public ClientPhoneUpdateService(CurrentActorService actor, ClientRecordRepository clients, ClientPhoneUpdateRepository updates) {
        this.actor = actor; this.clients = clients; this.updates = updates;
    }
    @Transactional
    public UpdateStatus request(String clientId, String phone) {
        String tenantId = actor.requireCurrentUser().tenantId();
        clients.findForUpdateByTenantIdAndFineractClientId(tenantId, clientId)
                .orElseThrow(() -> new NotFoundException("Client not found"));
        if (updates.existsByTenantIdAndClientIdAndState(tenantId, clientId, ClientPhoneUpdate.State.PENDING))
            throw new ConflictException("A client phone update is already pending");
        var update = new ClientPhoneUpdate();
        update.setTenantId(tenantId); update.setClientId(clientId); update.setPhone(phone.trim());
        update.setState(ClientPhoneUpdate.State.PENDING);
        return response(updates.saveAndFlush(update));
    }
    @Transactional(readOnly = true)
    public UpdateStatus status(String clientId, String id) {
        String tenantId = actor.requireCurrentUser().tenantId();
        return response(updates.findByTenantIdAndClientIdAndId(tenantId, clientId, id)
                .orElseThrow(() -> new NotFoundException("Client update not found")));
    }
    private UpdateStatus response(ClientPhoneUpdate update) {
        return new UpdateStatus(update.getId(), update.getClientId(), update.getState());
    }
}
