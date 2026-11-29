package com.credvenn.lm.scoring;

import static org.junit.jupiter.api.Assertions.*;
import com.credvenn.lm.applicationvariable.*;
import com.credvenn.lm.common.exception.NotFoundException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class QuestionnaireAssessmentServiceTest {
    @Test void responseLookupRequiresTenantApplicationAndAnalysisAndDoesNotExposeAnswers() {
        var jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MariaDB;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("CREATE TABLE scoring_assessment_snapshots (id VARCHAR(36), tenant_id VARCHAR(36), application_id VARCHAR(36), statement_analysis_id VARCHAR(36), request_key VARCHAR(100))");
        jdbc.execute("CREATE TABLE scoring_questionnaire_results (tenant_id VARCHAR(36), assessment_snapshot_id VARCHAR(36), result_status VARCHAR(20), score DECIMAL(5,2), result_json CLOB)");
        jdbc.update("INSERT INTO scoring_assessment_snapshots VALUES (?,?,?,?,?)", "snap", "tenant", "app", "analysis", "initial:analysis");
        jdbc.update("INSERT INTO scoring_questionnaire_results VALUES (?,?,?,?,?)", "tenant", "snap", "REVIEW", null,
                "{\"status\":\"REVIEW\",\"score\":null,\"factors\":[],\"reasonCodes\":[\"REQUIRED_ANSWER_MISSING:Q1\"]}");
        var query = new QuestionnaireAssessmentQuery(jdbc, new ObjectMapper());
        assertNull(query.findInitial("other", "app", "analysis"));
        assertNull(query.findInitial("tenant", "other", "analysis"));
        assertEquals(List.of("REQUIRED_ANSWER_MISSING:Q1"), query.findInitial("tenant", "app", "analysis").reasonCodes());
    }
    @Test void scoresPinnedSnapshotsOnceAndIsTenantScoped() throws Exception {
        var jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MariaDB;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("CREATE TABLE scoring_assessment_snapshots (id VARCHAR(36), tenant_id VARCHAR(36), scorecard_snapshot_json CLOB, answers_snapshot_json CLOB, PRIMARY KEY(tenant_id,id))");
        jdbc.execute("CREATE TABLE scoring_questionnaire_results (tenant_id VARCHAR(36), assessment_snapshot_id VARCHAR(36), result_status VARCHAR(20), score DECIMAL(5,2), result_json CLOB, calculator_version VARCHAR(40), created_at TIMESTAMP, PRIMARY KEY(tenant_id,assessment_snapshot_id))");
        var json = new ObjectMapper();
        var options = List.of(new ApplicationVariableDtos.Option("YES", "Yes", BigDecimal.valueOf(50)), new ApplicationVariableDtos.Option("NO", "No", BigDecimal.valueOf(100)));
        var def = new ApplicationVariableDtos.DefinitionResponse("q1", "LOANS", "Loans?", null, ApplicationVariableFieldType.SINGLE_SELECT,
                true, true, 0, 1, null, null, options, null, BigDecimal.TEN);
        var child = new ApplicationVariableDtos.DefinitionResponse("q2", "TYPES", "Types?", null, ApplicationVariableFieldType.MULTI_SELECT,
                true, true, 1, 1, null, null, List.of(new ApplicationVariableDtos.Option("BANK", "Bank", BigDecimal.valueOf(80))), null, BigDecimal.TEN);
        var draft = new ScorecardDtos.Draft(BigDecimal.valueOf(60), BigDecimal.valueOf(40), List.of(
                new ScorecardDtos.QuestionRule("q1", null), new ScorecardDtos.QuestionRule("q2", new ScorecardDtos.Condition("LOANS", Set.of("YES")))));
        var snapshot = new ScorecardDtos.Snapshot(draft, List.of(def, child));
        var answer = new ApplicationVariableDtos.AnswerResponse("q1", 1, "LOANS", "Loans?", null,
                ApplicationVariableFieldType.SINGLE_SELECT, null, List.of(new ApplicationVariableDtos.Option("NO", "No")));
        jdbc.update("INSERT INTO scoring_assessment_snapshots VALUES (?,?,?,?)", "snapshot", "tenant", json.writeValueAsString(snapshot), json.writeValueAsString(List.of(answer)));
        var service = new QuestionnaireAssessmentService(jdbc, json, new QuestionnaireScoreCalculator());
        assertThrows(NotFoundException.class, () -> service.calculateAndStore("other", "snapshot"));
        service.calculateAndStore("tenant", "snapshot");
        service.calculateAndStore("tenant", "snapshot");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_questionnaire_results", Integer.class));
        assertEquals(new BigDecimal("100.00"), jdbc.queryForObject("SELECT score FROM scoring_questionnaire_results", BigDecimal.class));
        assertTrue(jdbc.queryForObject("SELECT result_json FROM scoring_questionnaire_results", String.class).contains("NOT_APPLICABLE"));
    }
}
