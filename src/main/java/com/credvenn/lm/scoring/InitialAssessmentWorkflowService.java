package com.credvenn.lm.scoring;

import com.credvenn.lm.application.ApplicationService;
import com.credvenn.lm.application.ApplicationStatus;
import com.credvenn.lm.common.exception.NotFoundException;
import com.credvenn.lm.statement.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Applies only a new initial internal assessment; the caller owns the assessment transaction. */
@Service @RequiredArgsConstructor
public class InitialAssessmentWorkflowService {
    private static final String ACTOR = "internal-mpesa-scoring";
    private final ApplicationService applications;
    private final StatementAnalysisRepository analyses;
    private final StatementReviewRepository reviewRepository;
    private final StatementReviewService reviews;
    private final JdbcTemplate jdbc;

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(String tenantId, String applicationId, String analysisId, String snapshotId) {
        var app = applications.getRequiredForUpdate(tenantId, applicationId);
        var analysis = analyses.findForSubmissionUpdate(analysisId, tenantId)
                .orElseThrow(() -> new NotFoundException("Statement analysis not found"));
        if (!applicationId.equals(analysis.getApplicationId()) || !"INTERNAL_MPESA".equals(analysis.getProvider()))
            throw new IllegalStateException("Scoring workflow analysis mismatch");
        if (!analysis.isScoringWorkflowEnabled()) return;
        Integer done = jdbc.queryForObject("SELECT COUNT(*) FROM scoring_workflow_decisions WHERE tenant_id=? AND assessment_snapshot_id=?",
                Integer.class, tenantId, snapshotId);
        if (done != null && done > 0) return;
        var results = jdbc.query("""
                SELECT r.recommendation, r.result_status
                FROM scoring_combined_results r JOIN scoring_assessment_snapshots s
                  ON s.tenant_id=r.tenant_id AND s.id=r.assessment_snapshot_id
                WHERE r.tenant_id=? AND r.assessment_snapshot_id=? AND s.application_id=? AND s.statement_analysis_id=?
                """, (rs,n) -> new String[]{rs.getString(1),rs.getString(2)}, tenantId, snapshotId, applicationId, analysisId);
        if (results.size() != 1) throw new IllegalStateException("Combined assessment unavailable");
        String recommendation = results.getFirst()[0], resultStatus = results.getFirst()[1];
        if (!("COMPLETE".equals(resultStatus) || "REVIEW".equals(resultStatus))
                || !("APPROVE".equals(recommendation) || "DECLINE".equals(recommendation) || "REVIEW".equals(recommendation))
                || ("REVIEW".equals(resultStatus) && !"REVIEW".equals(recommendation)))
            throw new IllegalStateException("Invalid combined assessment result");

        var latest = analyses.findAllByTenantIdAndApplicationIdOrderByCreatedAtDesc(tenantId, applicationId).stream()
                .filter(a -> !"MANUAL_OVERRIDE".equalsIgnoreCase(a.getProvider())).findFirst();
        if (latest.isEmpty() || !analysisId.equals(latest.get().getId())) { record(tenantId,snapshotId,"SKIPPED","SUPERSEDED_ANALYSIS"); return; }
        if (app.getStatus() != ApplicationStatus.STATEMENT_MANUAL_REVIEW || analysis.getStatus() != StatementAnalysisStatus.MANUAL_REVIEW_REQUIRED) {
            record(tenantId,snapshotId,"SKIPPED","WORKFLOW_STAGE_CHANGED"); return;
        }
        if (reviewRepository.existsByTenantIdAndStatementAnalysisIdAndDecisionSource(tenantId,analysisId,StatementReviewSource.USER)) {
            record(tenantId,snapshotId,"SKIPPED","HUMAN_REVIEW_EXISTS"); return;
        }
        var applicationReview = reviews.getLatestForApplication(tenantId, applicationId);
        if (applicationReview.isPresent() && applicationReview.get().getDecisionSource() == StatementReviewSource.USER
                && (applicationReview.get().getStatementAnalysisId() == null || applicationReview.get().getStatementAnalysisId().isBlank())
                && !applicationReview.get().getCreatedAt().isBefore(analysis.getCreatedAt())) {
            record(tenantId,snapshotId,"SKIPPED","HUMAN_REVIEW_EXISTS"); return;
        }
        var status = switch (recommendation) {
            case "APPROVE" -> StatementAnalysisStatus.PASSED;
            case "DECLINE" -> StatementAnalysisStatus.FAILED;
            default -> StatementAnalysisStatus.MANUAL_REVIEW_REQUIRED;
        };
        var decision = switch (recommendation) {
            case "APPROVE" -> StatementReviewDecision.APPROVED;
            case "DECLINE" -> StatementReviewDecision.REJECTED;
            default -> StatementReviewDecision.MANUAL_REVIEW_REQUIRED;
        };
        String reason = "Internal scoring recommendation: " + recommendation;
        analysis.setStatus(status);
        analysis.setRecommendation(recommendation);
        analysis.setSummary(reason);
        analyses.save(analysis);
        reviews.recordDecision(tenantId,applicationId,analysisId,decision,StatementReviewSource.SYSTEM,ACTOR,reason);
        switch (recommendation) {
            case "APPROVE" -> applications.handleStatementPassed(tenantId,applicationId,ACTOR);
            case "DECLINE" -> applications.handleStatementFailed(tenantId,applicationId,ACTOR,reason);
            default -> applications.handleStatementManualReview(tenantId,applicationId,ACTOR,reason);
        }
        record(tenantId,snapshotId,"APPLIED",recommendation);
    }
    private void record(String tenantId, String snapshotId, String outcome, String reason) {
        jdbc.update("INSERT INTO scoring_workflow_decisions (tenant_id,assessment_snapshot_id,outcome,reason,created_at) VALUES (?,?,?,?,CURRENT_TIMESTAMP)",
                tenantId,snapshotId,outcome,reason);
    }
}
