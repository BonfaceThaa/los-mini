package com.credvenn.lm.fineract;

import com.credvenn.lm.common.api.PagedResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clients")
@Tag(name = "Fineract Clients")
@SecurityRequirement(name = "bearerAuth")
public class FineractClientController {

    private final FineractClientService fineractClientService;
    private final com.credvenn.lm.client.ClientPhoneUpdateService phoneUpdates;

    public FineractClientController(FineractClientService fineractClientService, com.credvenn.lm.client.ClientPhoneUpdateService phoneUpdates) {
        this.fineractClientService = fineractClientService;
        this.phoneUpdates = phoneUpdates;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('CLIENT_VIEW')")
    @Operation(summary = "List Fineract clients for the authenticated tenant")
    public ResponseEntity<PagedResponse<FineractDtos.FineractClientResponse>> listClients(
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "20") Integer size,
            @RequestParam(defaultValue = "displayName") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir) {
        return ResponseEntity.ok(fineractClientService.listCurrentTenantClients(page, size, sortBy, sortDir));
    }

    @PatchMapping("/{clientId}")
    @PreAuthorize("hasAuthority('CLIENT_UPDATE')")
    @Operation(summary = "Request a client phone update", description = "Returns 202 while Fineract and LOS are updated in the background. Poll the operation endpoint for the result.")
    public ResponseEntity<com.credvenn.lm.client.ClientPhoneUpdateService.UpdateStatus> updateClient(
            @PathVariable String clientId, @Valid @RequestBody com.credvenn.lm.client.ClientPhoneUpdateService.UpdateRequest request) {
        var result = phoneUpdates.request(clientId, request.phone());
        return ResponseEntity.accepted().header("Location", "/api/v1/clients/" + clientId + "/updates/" + result.id()).body(result);
    }

    @GetMapping("/{clientId}/updates/{operationId}")
    @PreAuthorize("hasAuthority('CLIENT_UPDATE')")
    @Operation(summary = "Get client update status")
    public ResponseEntity<com.credvenn.lm.client.ClientPhoneUpdateService.UpdateStatus> updateStatus(
            @PathVariable String clientId, @PathVariable String operationId) {
        return ResponseEntity.ok(phoneUpdates.status(clientId, operationId));
    }

    @GetMapping("/{clientId}")
    @PreAuthorize("hasAuthority('CLIENT_VIEW')")
    @Operation(summary = "Get a Fineract client for the authenticated tenant")
    public ResponseEntity<FineractDtos.FineractClientResponse> getClient(@PathVariable String clientId) {
        return ResponseEntity.ok(fineractClientService.getCurrentTenantClient(clientId));
    }
}
