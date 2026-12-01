package com.credvenn.lm.scoring;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.credvenn.lm.application.*;
import com.credvenn.lm.statement.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class InitialAssessmentWorkflowServiceTest {
    @Test void migrationKeepsExistingAnalysesDisabledAndCreatesTenantScopedDecisionTable() {
        var ds=new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MariaDB;DB_CLOSE_DELAY=-1","sa","");
        var jdbc=new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE application_statement_analyses (id VARCHAR(36), created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE application_statement_reviews (reviewed_at TIMESTAMP NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE scoring_assessment_snapshots (tenant_id VARCHAR(36),id VARCHAR(36),PRIMARY KEY(tenant_id,id))");
        jdbc.update("INSERT INTO application_statement_analyses VALUES ('old',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
        new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(new org.springframework.core.io.ClassPathResource("db/migration/V51__internal_scoring_workflow.sql")).execute(ds);
        assertFalse(jdbc.queryForObject("SELECT scoring_workflow_enabled FROM application_statement_analyses WHERE id='old'",Boolean.class));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM scoring_workflow_decisions",Integer.class));
    }
    private static class Context {
        final JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MariaDB;DB_CLOSE_DELAY=-1","sa",""));
        final ApplicationService applications=mock(ApplicationService.class);
        final StatementAnalysisRepository analyses=mock(StatementAnalysisRepository.class);
        final StatementReviewRepository reviewRepository=mock(StatementReviewRepository.class);
        final StatementReviewService reviews=mock(StatementReviewService.class);
        final LoanRequestApplication application=mock(LoanRequestApplication.class);
        final StatementAnalysis analysis=mock(StatementAnalysis.class);
        final InitialAssessmentWorkflowService service=new InitialAssessmentWorkflowService(applications,analyses,reviewRepository,reviews,jdbc);
        Context(String recommendation, String resultStatus) {
            jdbc.execute("CREATE TABLE scoring_assessment_snapshots (tenant_id VARCHAR(36),id VARCHAR(36),application_id VARCHAR(36),statement_analysis_id VARCHAR(36))");
            jdbc.execute("CREATE TABLE scoring_combined_results (tenant_id VARCHAR(36),assessment_snapshot_id VARCHAR(36),recommendation VARCHAR(20),result_status VARCHAR(20))");
            jdbc.execute("CREATE TABLE scoring_workflow_decisions (tenant_id VARCHAR(36),assessment_snapshot_id VARCHAR(36),outcome VARCHAR(20),reason VARCHAR(100),created_at TIMESTAMP,PRIMARY KEY(tenant_id,assessment_snapshot_id))");
            jdbc.update("INSERT INTO scoring_assessment_snapshots VALUES ('tenant','snap','app','analysis')");
            jdbc.update("INSERT INTO scoring_combined_results VALUES (?,?,?,?)","tenant","snap",recommendation,resultStatus);
            when(applications.getRequiredForUpdate("tenant","app")).thenReturn(application);
            when(application.getStatus()).thenReturn(ApplicationStatus.STATEMENT_MANUAL_REVIEW);
            when(analyses.findForSubmissionUpdate("analysis","tenant")).thenReturn(Optional.of(analysis));
            when(analysis.getApplicationId()).thenReturn("app"); when(analysis.getProvider()).thenReturn("INTERNAL_MPESA");
            when(analysis.getId()).thenReturn("analysis"); when(analysis.isScoringWorkflowEnabled()).thenReturn(true);
            when(analysis.getStatus()).thenReturn(StatementAnalysisStatus.MANUAL_REVIEW_REQUIRED);
            when(analyses.findAllByTenantIdAndApplicationIdOrderByCreatedAtDesc("tenant","app")).thenReturn(List.of(analysis));
            when(reviews.getLatestForApplication("tenant","app")).thenReturn(Optional.empty());
        }
        void apply() { service.apply("tenant","app","analysis","snap"); }
        String outcome() { return jdbc.queryForObject("SELECT outcome FROM scoring_workflow_decisions",String.class); }
    }
    @ParameterizedTest @CsvSource({"APPROVE,COMPLETE,PASSED,APPROVED", "DECLINE,COMPLETE,FAILED,REJECTED", "REVIEW,COMPLETE,MANUAL_REVIEW_REQUIRED,MANUAL_REVIEW_REQUIRED", "REVIEW,REVIEW,MANUAL_REVIEW_REQUIRED,MANUAL_REVIEW_REQUIRED"})
    void appliesRecommendationOnce(String recommendation,String resultStatus,StatementAnalysisStatus status,StatementReviewDecision decision) {
        var c=new Context(recommendation,resultStatus);
        c.apply(); c.apply();
        verify(c.analysis,times(1)).setStatus(status);
        verify(c.analysis,times(1)).setRecommendation(recommendation);
        verify(c.reviews,times(1)).recordDecision(eq("tenant"),eq("app"),eq("analysis"),eq(decision),eq(StatementReviewSource.SYSTEM),anyString(),anyString());
        if (recommendation.equals("APPROVE")) verify(c.applications,times(1)).handleStatementPassed(eq("tenant"),eq("app"),anyString());
        if (recommendation.equals("DECLINE")) verify(c.applications,times(1)).handleStatementFailed(eq("tenant"),eq("app"),anyString(),anyString());
        if (recommendation.equals("REVIEW")) verify(c.applications,times(1)).handleStatementManualReview(eq("tenant"),eq("app"),anyString(),anyString());
        assertEquals("APPLIED",c.outcome());
    }
    @Test void preservesHumanDecisionAndApplicationThatMovedOn() {
        var human=new Context("APPROVE","COMPLETE");
        when(human.reviewRepository.existsByTenantIdAndStatementAnalysisIdAndDecisionSource("tenant","analysis",StatementReviewSource.USER)).thenReturn(true);
        human.apply(); assertEquals("SKIPPED",human.outcome()); verify(human.reviews,never()).recordDecision(anyString(),anyString(),anyString(),any(),any(),anyString(),anyString());
        var later=new Context("DECLINE","COMPLETE"); when(later.application.getStatus()).thenReturn(ApplicationStatus.OFFERS_READY);
        later.apply(); assertEquals("SKIPPED",later.outcome()); verify(later.analyses,never()).save(any());
    }
    @Test void supersededOrLegacyAnalysesCannotApply() {
        var old=new Context("APPROVE","COMPLETE");
        var newer=mock(StatementAnalysis.class); when(newer.getId()).thenReturn("newer"); when(newer.getProvider()).thenReturn("INTERNAL_MPESA");
        when(old.analyses.findAllByTenantIdAndApplicationIdOrderByCreatedAtDesc("tenant","app")).thenReturn(List.of(newer,old.analysis));
        old.apply(); assertEquals("SKIPPED",old.outcome()); verify(old.analyses,never()).save(any());
        var legacy=new Context("APPROVE","COMPLETE"); when(legacy.analysis.isScoringWorkflowEnabled()).thenReturn(false);
        legacy.apply(); assertEquals(0,legacy.jdbc.queryForObject("SELECT COUNT(*) FROM scoring_workflow_decisions",Integer.class));
    }
    @Test void refusesOtherTenantAndInvalidResult() {
        var c=new Context("APPROVE","REVIEW");
        assertThrows(IllegalStateException.class,c::apply);
        assertEquals(0,c.jdbc.queryForObject("SELECT COUNT(*) FROM scoring_workflow_decisions",Integer.class));
        assertThrows(Exception.class,()->c.service.apply("other","app","analysis","snap"));
    }
    @Test void failureLeavesNoMarkerAndCanBeRetried() {
        var c=new Context("APPROVE","COMPLETE");
        doThrow(new IllegalStateException("readiness unavailable")).doNothing().when(c.applications)
                .handleStatementPassed(eq("tenant"),eq("app"),anyString());
        var transaction=new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(c.jdbc.getDataSource()));
        assertThrows(IllegalStateException.class,()->transaction.executeWithoutResult(status -> c.apply()));
        assertEquals(0,c.jdbc.queryForObject("SELECT COUNT(*) FROM scoring_workflow_decisions",Integer.class));
        transaction.executeWithoutResult(status -> c.apply());
        assertEquals("APPLIED",c.outcome());
    }
}
