package com.credvenn.lm.scoring;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class CombinedAssessmentServiceTest {
    @Test void migrationCreatesTenantScopedResultTable() {
        var dataSource=new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MariaDB;DB_CLOSE_DELAY=-1","sa","");
        var jdbc=new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE scoring_assessment_snapshots (tenant_id VARCHAR(36), id VARCHAR(36), PRIMARY KEY(tenant_id,id))");
        new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                new org.springframework.core.io.ClassPathResource("db/migration/V50__combined_scoring_results.sql")).execute(dataSource);
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM scoring_combined_results",Integer.class));
    }
    @Test void storesOnceFromPinnedScoresAndIsTenantScoped() throws Exception {
        var jdbc=new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MariaDB;DB_CLOSE_DELAY=-1","sa",""));
        jdbc.execute("CREATE TABLE scoring_assessment_snapshots (tenant_id VARCHAR(36), id VARCHAR(36), scorecard_snapshot_json CLOB, PRIMARY KEY(tenant_id,id))");
        jdbc.execute("CREATE TABLE scoring_statement_results (tenant_id VARCHAR(36), assessment_snapshot_id VARCHAR(36), result_status VARCHAR(20), score DECIMAL(5,2))");
        jdbc.execute("CREATE TABLE scoring_questionnaire_results (tenant_id VARCHAR(36), assessment_snapshot_id VARCHAR(36), result_status VARCHAR(20), score DECIMAL(5,2))");
        jdbc.execute("CREATE TABLE scoring_combined_results (tenant_id VARCHAR(36), assessment_snapshot_id VARCHAR(36), result_status VARCHAR(20), statement_score DECIMAL(5,2), questionnaire_score DECIMAL(5,2), unrounded_score DECIMAL(12,6), credit_score INT, risk_tier VARCHAR(30), recommendation VARCHAR(20), result_json CLOB, calculator_version VARCHAR(40), created_at TIMESTAMP, PRIMARY KEY(tenant_id,assessment_snapshot_id))");
        var json=new ObjectMapper();
        jdbc.update("INSERT INTO scoring_assessment_snapshots VALUES (?,?,?)","tenant","snapshot",json.writeValueAsString(new ScorecardDtos.Snapshot(CombinedAssessmentCalculatorTest.policy(),List.of())));
        jdbc.update("INSERT INTO scoring_statement_results VALUES (?,?,?,?)","tenant","snapshot","COMPLETE",new BigDecimal("70.00"));
        jdbc.update("INSERT INTO scoring_questionnaire_results VALUES (?,?,?,?)","tenant","snapshot","COMPLETE",new BigDecimal("80.00"));
        var service=new CombinedAssessmentService(jdbc,json,new StatementPolicyValidator(),new CombinedAssessmentCalculator());
        assertThrows(IllegalStateException.class,()->service.calculateAndStore("other","snapshot"));
        service.calculateAndStore("tenant","snapshot");
        jdbc.update("UPDATE scoring_statement_results SET score=0 WHERE tenant_id=?", "tenant");
        service.calculateAndStore("tenant","snapshot");
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM scoring_combined_results",Integer.class));
        assertEquals(74,jdbc.queryForObject("SELECT credit_score FROM scoring_combined_results WHERE tenant_id=?",Integer.class,"tenant"));
        assertEquals("GOOD",jdbc.queryForObject("SELECT risk_tier FROM scoring_combined_results WHERE tenant_id=?",String.class,"tenant"));
        jdbc.update("INSERT INTO scoring_assessment_snapshots VALUES (?,?,?)","tenant","review",json.writeValueAsString(new ScorecardDtos.Snapshot(CombinedAssessmentCalculatorTest.policy(),List.of())));
        jdbc.update("INSERT INTO scoring_statement_results VALUES (?,?,?,?)","tenant","review","REVIEW",null);
        jdbc.update("INSERT INTO scoring_questionnaire_results VALUES (?,?,?,?)","tenant","review","COMPLETE",new BigDecimal("80.00"));
        service.calculateAndStore("tenant","review");
        assertEquals("REVIEW",jdbc.queryForObject("SELECT recommendation FROM scoring_combined_results WHERE tenant_id=? AND assessment_snapshot_id=?",String.class,"tenant","review"));
        assertNull(jdbc.queryForObject("SELECT credit_score FROM scoring_combined_results WHERE tenant_id=? AND assessment_snapshot_id=?",Integer.class,"tenant","review"));
    }
}
