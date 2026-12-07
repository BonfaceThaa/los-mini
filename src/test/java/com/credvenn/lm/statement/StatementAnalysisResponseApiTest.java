package com.credvenn.lm.statement;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credvenn.lm.security.AuthenticatedUser;
import com.credvenn.lm.security.CurrentActorService;
import com.credvenn.stmt.analyzer.core.AnalysisInput;
import com.credvenn.stmt.analyzer.core.DefaultStatementAnalyzer;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class StatementAnalysisResponseApiTest {
    @Test void exposesCombinedInternalScoreAndPreservesHumanOutcome() throws Exception {
        var service=mock(StatementAnalysisService.class); var actors=mock(CurrentActorService.class);
        var questionnaire=mock(com.credvenn.lm.scoring.QuestionnaireAssessmentQuery.class);
        var scoring=mock(com.credvenn.lm.scoring.CombinedAssessmentQuery.class);
        when(actors.requireCurrentUser()).thenReturn(new AuthenticatedUser("user","tenant-1","officer",null,List.of(),List.of()));
        var analysis=new StatementAnalysis(); analysis.setProvider("INTERNAL_MPESA"); analysis.setStatus(StatementAnalysisStatus.MANUAL_REVIEW_REQUIRED);
        analysis.setRecommendation("REVIEW"); org.springframework.test.util.ReflectionTestUtils.setField(analysis,"id","analysis-1");
        when(service.get("tenant-1","app-1")).thenReturn(new StatementDtos.StatementAssessmentResponse(
                StatementAnalysisService.toAnalysisResponse(analysis,null,List.of(),null),null,StatementEffectiveOutcome.APPROVED));
        when(scoring.findInitial("tenant-1","app-1","analysis-1")).thenReturn(new com.credvenn.lm.scoring.CombinedAssessmentQuery.Response(
                "COMPLETE",1,new java.math.BigDecimal("50.00"),new java.math.BigDecimal("65.33"),new java.math.BigDecimal("60"),
                new java.math.BigDecimal("40"),new java.math.BigDecimal("56.132"),56,"FAIR","REVIEW",List.of(),"combined-score-v1",
                java.time.Instant.parse("2026-11-30T10:00:00Z"),null));
        var mvc=MockMvcBuilders.standaloneSetup(new StatementAnalysisController(service,actors,questionnaire,scoring)).build();
        var response=mvc.perform(get("/api/v1/applications/app-1/statement-analysis")).andExpect(status().isOk()).andReturn();
        var body=new ObjectMapper().readTree(response.getResponse().getContentAsString());
        assertEquals(56,body.path("analysis").path("creditScore").asInt());
        assertEquals("FAIR",body.path("analysis").path("riskTier").asText());
        assertEquals("REVIEW",body.path("scoringAssessment").path("recommendation").asText());
        assertEquals("APPROVED",body.path("effectiveOutcome").asText());
        verify(scoring).findInitial("tenant-1","app-1","analysis-1");
    }
    @Test void internalResponseIncludesQuestionnaireSummaryFromSameTenant() throws Exception {
        var service = mock(StatementAnalysisService.class);
        var actors = mock(CurrentActorService.class);
        var questionnaire = mock(com.credvenn.lm.scoring.QuestionnaireAssessmentQuery.class);
        when(actors.requireCurrentUser()).thenReturn(new AuthenticatedUser("user", "tenant-1", "officer", null, List.of(), List.of()));
        var analysis = new StatementAnalysis(); analysis.setProvider("INTERNAL_MPESA");
        analysis.setStatus(StatementAnalysisStatus.MANUAL_REVIEW_REQUIRED);
        org.springframework.test.util.ReflectionTestUtils.setField(analysis, "id", "analysis-1");
        when(service.get("tenant-1", "app-1")).thenReturn(new StatementDtos.StatementAssessmentResponse(
                StatementAnalysisService.toAnalysisResponse(analysis, null, List.of(), null), null, StatementEffectiveOutcome.MANUAL_REVIEW_REQUIRED));
        when(questionnaire.findInitial("tenant-1", "app-1", "analysis-1")).thenReturn(
                new com.credvenn.lm.scoring.QuestionnaireAssessmentQuery.Response("COMPLETE", new java.math.BigDecimal("70.67"), List.of()));
        var mvc = MockMvcBuilders.standaloneSetup(new StatementAnalysisController(service, actors, questionnaire)).build();
        var response = mvc.perform(get("/api/v1/applications/app-1/statement-analysis")).andExpect(status().isOk()).andReturn();
        var body = new ObjectMapper().readTree(response.getResponse().getContentAsString());
        assertEquals("70.67", body.path("questionnaireAssessment").path("score").decimalValue().toPlainString());
        assertEquals("MANUAL_REVIEW_REQUIRED", body.path("effectiveOutcome").asText());
        verify(questionnaire).findInitial("tenant-1", "app-1", "analysis-1");
    }
    @Test void reviewReturnsNullScoreAndNoEvidenceAndCladfyDoesNotQueryScoring() throws Exception {
        var service=mock(StatementAnalysisService.class);
        var actors=mock(CurrentActorService.class);
        var questionnaire=mock(com.credvenn.lm.scoring.QuestionnaireAssessmentQuery.class);
        var scoring=mock(com.credvenn.lm.scoring.CombinedAssessmentQuery.class);
        when(actors.requireCurrentUser()).thenReturn(new AuthenticatedUser("user","tenant-1","officer",null,List.of(),List.of()));
        var analysis=new StatementAnalysis(); analysis.setProvider("INTERNAL_MPESA"); analysis.setStatus(StatementAnalysisStatus.MANUAL_REVIEW_REQUIRED);
        org.springframework.test.util.ReflectionTestUtils.setField(analysis,"id","analysis-1");
        when(service.get("tenant-1","app-1")).thenReturn(new StatementDtos.StatementAssessmentResponse(
                StatementAnalysisService.toAnalysisResponse(analysis,null,List.of(),null),null,StatementEffectiveOutcome.MANUAL_REVIEW_REQUIRED));
        var factor=new com.credvenn.lm.scoring.CombinedAssessmentQuery.Factor("DEPOSIT_COUNT",null,null,java.math.BigDecimal.ONE,false,List.of("MEASUREMENT_UNAVAILABLE"));
        var statement=new com.credvenn.lm.scoring.CombinedAssessmentQuery.StatementComponent("REVIEW",null,List.of(),List.of("2026-01:PARTIAL:UNDETERMINED"),List.of("INSUFFICIENT_USABLE_MONTHS"),List.of(factor));
        when(scoring.findInitial("tenant-1","app-1","analysis-1")).thenReturn(new com.credvenn.lm.scoring.CombinedAssessmentQuery.Response(
                "REVIEW",1,null,new java.math.BigDecimal("65.33"),new java.math.BigDecimal("60"),new java.math.BigDecimal("40"),null,null,null,
                "REVIEW",List.of("STATEMENT_COMPONENT_REQUIRES_REVIEW"),"combined-score-v1",java.time.Instant.parse("2026-11-30T10:00:00Z"),statement));
        var mvc=MockMvcBuilders.standaloneSetup(new StatementAnalysisController(service,actors,questionnaire,scoring)).build();
        var response=mvc.perform(get("/api/v1/applications/app-1/statement-analysis")).andExpect(status().isOk()).andReturn();
        var body=new ObjectMapper().readTree(response.getResponse().getContentAsString());
        assertTrue(body.path("analysis").path("creditScore").isNull());
        assertTrue(body.path("analysis").path("riskTier").isNull());
        assertEquals("INSUFFICIENT_USABLE_MONTHS",body.path("scoringAssessment").path("statement").path("reasons").get(0).asText());
        assertFalse(body.path("scoringAssessment").path("statement").path("factors").get(0).has("evidence"));
        reset(scoring);
        analysis.setProvider("CLADFY");
        when(service.get("tenant-1","app-1")).thenReturn(new StatementDtos.StatementAssessmentResponse(
                StatementAnalysisService.toAnalysisResponse(analysis,null,List.of(),null),null,StatementEffectiveOutcome.APPROVED));
        response=mvc.perform(get("/api/v1/applications/app-1/statement-analysis")).andExpect(status().isOk()).andReturn();
        assertFalse(new ObjectMapper().readTree(response.getResponse().getContentAsString()).has("scoringAssessment"));
        verifyNoInteractions(scoring);
    }
    @Test
    void sameEndpointReturnsInternalSectionsAndPreservesCladfyShape() throws Exception {
        var service = mock(StatementAnalysisService.class);
        var actors = mock(CurrentActorService.class);
        when(actors.requireCurrentUser()).thenReturn(new AuthenticatedUser("user", "tenant-1", "officer", "user@example.test", List.of(), List.of()));
        var mvc = MockMvcBuilders.standaloneSetup(new StatementAnalysisController(service, actors)).build();
        var analysis = new StatementAnalysis();
        analysis.setProvider("INTERNAL_MPESA");
        analysis.setStatus(StatementAnalysisStatus.MANUAL_REVIEW_REQUIRED);
        analysis.setCompletedAt(java.time.Instant.parse("2026-11-30T10:00:00Z"));
        org.springframework.test.util.ReflectionTestUtils.setField(analysis, "id", "analysis-1");
        try (var pdf = getClass().getResourceAsStream("/fixtures/balance-example.pdf")) {
            var result = new DefaultStatementAnalyzer().analyze(new AnalysisInput(pdf.readAllBytes(), null, "MPESA", "analysis-1"));
            when(service.get("tenant-1", "app-1")).thenReturn(new StatementDtos.StatementAssessmentResponse(
                    StatementAnalysisService.toAnalysisResponse(analysis, null, List.of(), result), null, StatementEffectiveOutcome.MANUAL_REVIEW_REQUIRED));
        }
        var response = mvc.perform(get("/api/v1/applications/app-1/statement-analysis")).andExpect(status().isOk()).andReturn();
        var body = new ObjectMapper().readTree(response.getResponse().getContentAsString());
        assertEquals("32076.81", body.path("analysis").path("statement").path("totalInflow").decimalValue().toPlainString());
        assertEquals("2026-11-30T10:00:00Z", body.path("analysis").path("lastAnalyzedOn").asText());
        assertTrue(body.path("analysis").path("categories").path("categories").isArray());
        assertTrue(body.path("analysis").path("monthlyMetrics").isArray());
        assertEquals(0, new java.math.BigDecimal("7140.00").compareTo(body.path("analysis").path("monthlyRepaymentCapacity").path("amount").decimalValue()));
        assertEquals(1, body.path("analysis").path("monthlyRepaymentCapacity").path("selectedMonths").size());
        verify(service).get("tenant-1", "app-1");

        analysis.setProvider("CLADFY");
        when(service.get("tenant-1", "app-1")).thenReturn(new StatementDtos.StatementAssessmentResponse(
                StatementAnalysisService.toAnalysisResponse(analysis, null, List.of(), null), null, StatementEffectiveOutcome.APPROVED));
        response = mvc.perform(get("/api/v1/applications/app-1/statement-analysis")).andExpect(status().isOk()).andReturn();
        body = new ObjectMapper().readTree(response.getResponse().getContentAsString());
        assertFalse(body.path("analysis").has("statement"));
        assertFalse(body.path("analysis").has("categories"));
        assertFalse(body.path("analysis").has("monthlyMetrics"));
        assertFalse(body.path("analysis").has("monthlyRepaymentCapacity"));
        assertTrue(body.path("analysis").has("transactions"));
        var authorize = StatementAnalysisController.class.getMethod("get", String.class).getAnnotation(PreAuthorize.class);
        assertEquals("hasAuthority('CREDIT_CHECK_VIEW')", authorize.value());
    }
}
