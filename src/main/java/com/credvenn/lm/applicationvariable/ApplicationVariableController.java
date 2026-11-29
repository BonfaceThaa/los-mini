package com.credvenn.lm.applicationvariable;

import com.credvenn.lm.security.CurrentActorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/application-variable-definitions")
@Tag(name = "Application Questionnaire", description = "Tenant-managed additional questions used when creating loan applications")
@SecurityRequirement(name = "bearerAuth")
public class ApplicationVariableController {
    private final ApplicationVariableService service;
    private final CurrentActorService currentActorService;

    public ApplicationVariableController(ApplicationVariableService service, CurrentActorService currentActorService) {
        this.service = service; this.currentActorService = currentActorService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('LOAN_CREATE','APPLICATION_VARIABLE_MANAGE')")
    @Operation(summary = "Get the tenant application questionnaire", description = "Returns shared and profile-specific questions in display order. Omitted profile code uses the active tenant default. A missing default or unsupported/inactive profile is rejected. Requires LOAN_CREATE or APPLICATION_VARIABLE_MANAGE.")
    public ResponseEntity<List<ApplicationVariableDtos.DefinitionResponse>> list(
            @Parameter(description = "Exclude inactive questions") @RequestParam(defaultValue = "true") boolean activeOnly,
            @RequestParam(required = false) String originationProfileCode) {
        var result = service.list(currentActorService.requireCurrentUser().tenantId(), activeOnly, originationProfileCode);
        boolean canManage = SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(a -> "APPLICATION_VARIABLE_MANAGE".equals(a.getAuthority()));
        return ResponseEntity.ok(canManage ? result : result.stream().map(ApplicationVariableController::withoutScoring).toList());
    }

    @GetMapping("/all")
    @PreAuthorize("hasAuthority('APPLICATION_VARIABLE_MANAGE')")
    @Operation(summary = "List definitions for administration", description = "Requires APPLICATION_VARIABLE_MANAGE. All profiles and shared questions, including drafts. Optional profile code filters to that profile plus shared questions. Does not require or use a tenant default.")
    public ResponseEntity<List<ApplicationVariableDtos.DefinitionResponse>> listAll(
            @RequestParam(defaultValue = "false") boolean activeOnly,
            @RequestParam(required = false) String originationProfileCode) {
        return ResponseEntity.ok(service.listAll(currentActorService.requireCurrentUser().tenantId(), activeOnly, originationProfileCode));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('APPLICATION_VARIABLE_MANAGE')")
    @Operation(summary = "Create an application question")
    public ResponseEntity<ApplicationVariableDtos.DefinitionResponse> create(
            @Valid @RequestBody ApplicationVariableDtos.DefinitionRequest request) {
        return ResponseEntity.ok(service.create(currentActorService.requireCurrentUser().tenantId(), request));
    }

    @PutMapping("/{definitionId}")
    @PreAuthorize("hasAuthority('APPLICATION_VARIABLE_MANAGE')")
    @Operation(summary = "Update an application question", description = "The stable question code cannot change. Updating increments the definition version; submitted answers retain snapshots. PUT replaces scope: omitted/null originationProfileCode makes the question shared; retain the code to keep a profile-specific question.")
    public ResponseEntity<ApplicationVariableDtos.DefinitionResponse> update(@PathVariable String definitionId,
            @Valid @RequestBody ApplicationVariableDtos.DefinitionRequest request) {
        return ResponseEntity.ok(service.update(currentActorService.requireCurrentUser().tenantId(), definitionId, request));
    }

    @PostMapping("/{definitionId}/activate")
    @PreAuthorize("hasAuthority('APPLICATION_VARIABLE_MANAGE')")
    @Operation(summary = "Activate an application question")
    public ResponseEntity<ApplicationVariableDtos.DefinitionResponse> activate(@PathVariable String definitionId) {
        return ResponseEntity.ok(service.setActive(currentActorService.requireCurrentUser().tenantId(), definitionId, true));
    }

    @PostMapping("/{definitionId}/deactivate")
    @PreAuthorize("hasAuthority('APPLICATION_VARIABLE_MANAGE')")
    @Operation(summary = "Deactivate an application question")
    public ResponseEntity<ApplicationVariableDtos.DefinitionResponse> deactivate(@PathVariable String definitionId) {
        return ResponseEntity.ok(service.setActive(currentActorService.requireCurrentUser().tenantId(), definitionId, false));
    }

    private static ApplicationVariableDtos.DefinitionResponse withoutScoring(ApplicationVariableDtos.DefinitionResponse d) {
        return new ApplicationVariableDtos.DefinitionResponse(d.id(), d.code(), d.label(), d.sectionName(), d.fieldType(),
                d.required(), d.active(), d.displayOrder(), d.definitionVersion(), d.minimumSelections(), d.maximumSelections(),
                d.options().stream().map(o -> new ApplicationVariableDtos.Option(o.value(), o.label())).toList(), d.originationProfileId(), null, d.applicabilityCondition());
    }
}
