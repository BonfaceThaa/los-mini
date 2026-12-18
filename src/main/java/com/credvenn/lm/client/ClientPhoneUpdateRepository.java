package com.credvenn.lm.client;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface ClientPhoneUpdateRepository extends JpaRepository<ClientPhoneUpdate, String> {
    Optional<ClientPhoneUpdate> findByTenantIdAndClientIdAndId(String tenantId, String clientId, String id);
    boolean existsByTenantIdAndClientIdAndState(String tenantId, String clientId, ClientPhoneUpdate.State state);
    List<ClientPhoneUpdate> findTop20ByTenantIdAndStateOrderByCreatedAtAsc(String tenantId, ClientPhoneUpdate.State state);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ClientPhoneUpdate> findForUpdateByTenantIdAndClientIdAndId(String tenantId, String clientId, String id);
}
