package com.credvenn.lm.statement;

import com.credvenn.lm.security.CurrentActorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.beans.factory.annotation.Autowired;
import com.credvenn.lm.scoring.QuestionnaireAssessmentQuery;
import com.credvenn.lm.scoring.CombinedAssessmentQuery;

@RestController
@RequestMapping("/api/v1/applications/{applicationId}/statement-analysis")
@Tag(name = "Credit Check")
@SecurityRequirement(name = "bearerAuth")
public class StatementAnalysisController {

    private final StatementAnalysisService statementAnalysisService;
    private final CurrentActorService currentActorService;
    private final QuestionnaireAssessmentQuery questionnaireAssessmentQuery;
    private final CombinedAssessmentQuery combinedAssessmentQuery;

    public StatementAnalysisController(StatementAnalysisService statementAnalysisService, CurrentActorService currentActorService) {
        this(statementAnalysisService, currentActorService, null, null);
    }

    public StatementAnalysisController(StatementAnalysisService statementAnalysisService, CurrentActorService currentActorService,
            QuestionnaireAssessmentQuery questionnaireAssessmentQuery) {
        this(statementAnalysisService,currentActorService,questionnaireAssessmentQuery,null);
    }

    @Autowired
    public StatementAnalysisController(StatementAnalysisService statementAnalysisService, CurrentActorService currentActorService,
            QuestionnaireAssessmentQuery questionnaireAssessmentQuery, CombinedAssessmentQuery combinedAssessmentQuery) {
        this.statementAnalysisService = statementAnalysisService;
        this.currentActorService = currentActorService;
        this.questionnaireAssessmentQuery = questionnaireAssessmentQuery;
        this.combinedAssessmentQuery = combinedAssessmentQuery;
    }

    @PostMapping("/run")
    @PreAuthorize("hasAuthority('CREDIT_CHECK_RUN')")
    @Operation(summary = "Run statement analysis asynchronously")
    public ResponseEntity<StatementDtos.StatementAssessmentResponse> run(
            @PathVariable String applicationId,
            @RequestParam("documentId") String documentId,
            @RequestParam(value = "simulateOutcome", required = false) String simulateOutcome) {
        var actor = currentActorService.requireCurrentUser();
        return ResponseEntity.ok(statementAnalysisService.run(
                actor.tenantId(),
                applicationId,
                documentId,
                actor.username(),
                simulateOutcome));
    }

    @PostMapping("/manual-pass")
    @PreAuthorize("hasAuthority('CREDIT_MANUAL_APPROVE')")
    @Operation(summary = "Manually pass statement analysis without overwriting provider results")
    public ResponseEntity<StatementDtos.StatementAssessmentResponse> manualPass(
            @PathVariable String applicationId,
            @Valid @RequestBody StatementDtos.ManualStatementPassRequest request) {
        var actor = currentActorService.requireCurrentUser();
        return ResponseEntity.ok(statementAnalysisService.manualPass(
                actor.tenantId(),
                applicationId,
                actor.username(),
                request));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('CREDIT_CHECK_VIEW')")
    @Operation(summary = "Get the latest provider statement analysis plus any review decision")
    public ResponseEntity<StatementDtos.StatementAssessmentResponse> get(@PathVariable String applicationId) {
        var actor = currentActorService.requireCurrentUser();
        var response = statementAnalysisService.get(actor.tenantId(), applicationId);
        var analysis = response.analysis();
        var questionnaire = questionnaireAssessmentQuery != null && analysis != null && analysis.id() != null
                && "INTERNAL_MPESA".equalsIgnoreCase(analysis.provider())
                ? questionnaireAssessmentQuery.findInitial(actor.tenantId(), applicationId, analysis.id()) : null;
        var scoring = combinedAssessmentQuery != null && analysis != null && analysis.id() != null
                && "INTERNAL_MPESA".equalsIgnoreCase(analysis.provider())
                ? combinedAssessmentQuery.findInitial(actor.tenantId(), applicationId, analysis.id()) : null;
        if (scoring != null) analysis=analysis.withInternalScore(scoring.creditScore(),scoring.riskTier());
        return ResponseEntity.ok(new StatementDtos.StatementAssessmentResponse(analysis, response.review(), response.effectiveOutcome(), questionnaire, scoring));
    }
}
