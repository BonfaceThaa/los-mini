package com.credvenn.lm.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import com.credvenn.lm.fineract.FineractGateway;
import com.credvenn.lm.tenant.Tenant;
import com.credvenn.lm.tenant.TenantService;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ClientPhoneUpdateProcessorTest {
    private final ClientPhoneUpdateRepository updates = mock(ClientPhoneUpdateRepository.class);
    private final ClientRecordRepository clients = mock(ClientRecordRepository.class);
    private final TenantService tenants = mock(TenantService.class);
    private final FineractGateway gateway = mock(FineractGateway.class);
    private final ClientPhoneUpdateProcessor processor = new ClientPhoneUpdateProcessor(updates, clients, tenants, gateway);

    @Test
    void updatesLocalPhoneOnlyAfterFineractSuccess() {
        var client = client(); var update = update(); var tenant = new Tenant();
        when(tenants.getRequiredTenant("tenant")).thenReturn(tenant);
        processor.process("tenant", "42", "op");
        verify(gateway).updateClientPhone(tenant, "42", "254712345678");
        assertEquals("254712345678", client.getMobileNo());
        assertEquals(ClientPhoneUpdate.State.SUCCEEDED, update.getState());
    }

    @Test
    void leavesLocalPhoneUnchangedWhenFineractFails() {
        var client = client(); var update = update(); var tenant = new Tenant();
        when(tenants.getRequiredTenant("tenant")).thenReturn(tenant);
        doThrow(new IllegalStateException("unavailable")).when(gateway).updateClientPhone(tenant, "42", "254712345678");
        processor.process("tenant", "42", "op");
        assertEquals("old", client.getMobileNo());
        assertEquals(ClientPhoneUpdate.State.FAILED, update.getState());
    }

    @Test
    void doesNotProcessAlreadyCompletedUpdate() {
        var client = client(); var update = update();
        update.setState(ClientPhoneUpdate.State.SUCCEEDED);
        processor.process("tenant", "42", "op");
        verifyNoInteractions(gateway);
        assertEquals("old", client.getMobileNo());
    }

    private ClientRecord client() {
        var client = new ClientRecord(); client.setMobileNo("old");
        when(clients.findForUpdateByTenantIdAndFineractClientId("tenant", "42")).thenReturn(Optional.of(client));
        return client;
    }
    private ClientPhoneUpdate update() {
        var update = new ClientPhoneUpdate(); update.setPhone("254712345678"); update.setState(ClientPhoneUpdate.State.PENDING);
        when(updates.findForUpdateByTenantIdAndClientIdAndId("tenant", "42", "op")).thenReturn(Optional.of(update));
        return update;
    }
}
