package com.credvenn.lm.scoring;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class CombinedAssessmentQueryTest {
    @Test void scopesResultsAndOmitsTransactionEvidence() throws Exception {
        var jdbc=new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MariaDB;DB_CLOSE_DELAY=-1","sa",""));
        jdbc.execute("CREATE TABLE scoring_assessment_snapshots (tenant_id VARCHAR(36),id VARCHAR(36),application_id VARCHAR(36),statement_analysis_id VARCHAR(36),scorecard_version_id VARCHAR(36),request_key VARCHAR(100))");
        jdbc.execute("CREATE TABLE scoring_scorecard_versions (tenant_id VARCHAR(36),id VARCHAR(36),version_number INT)");
        jdbc.execute("CREATE TABLE scoring_combined_results (tenant_id VARCHAR(36),assessment_snapshot_id VARCHAR(36),result_json CLOB,created_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE scoring_statement_results (tenant_id VARCHAR(36),assessment_snapshot_id VARCHAR(36),result_json CLOB)");
        jdbc.execute("CREATE TABLE application_statement_analyses (tenant_id VARCHAR(36),id VARCHAR(36),application_id VARCHAR(36),provider VARCHAR(30),status VARCHAR(50))");
        var json=new ObjectMapper().registerModule(new JavaTimeModule());
        var policy=CombinedAssessmentCalculatorTest.policy();
        var combined=new CombinedAssessmentCalculator().calculate(new CombinedAssessmentCalculator.Component("COMPLETE",new BigDecimal("50.00")),
                new CombinedAssessmentCalculator.Component("COMPLETE",new BigDecimal("65.33")),policy);
        var statement=new StatementFactorCalculator.Result("COMPLETE",new BigDecimal("50.00"),"v1",null,null,List.of("2026-01"),List.of(),List.of(),
                List.of(new StatementFactorCalculator.Factor("DEPOSIT_COUNT",BigDecimal.ONE,new BigDecimal("50"),BigDecimal.ONE,false,List.of("private-row-id"),List.of())));
        jdbc.update("INSERT INTO scoring_assessment_snapshots VALUES (?,?,?,?,?,?)","tenant","snap","app","analysis","version","initial:analysis");
        jdbc.update("INSERT INTO scoring_scorecard_versions VALUES (?,?,?)","tenant","version",2);
        jdbc.update("INSERT INTO scoring_combined_results VALUES (?,?,?,CURRENT_TIMESTAMP)","tenant","snap",json.writeValueAsString(combined));
        jdbc.update("INSERT INTO scoring_statement_results VALUES (?,?,?)","tenant","snap",json.writeValueAsString(statement));
        jdbc.update("INSERT INTO application_statement_analyses VALUES (?,?,?,?,?)","tenant","analysis","app","INTERNAL_MPESA","MANUAL_REVIEW_REQUIRED");
        var query=new CombinedAssessmentQuery(jdbc,json);
        assertNull(query.findInitial("other","app","analysis"));
        assertNull(query.findInitial("tenant","other","analysis"));
        assertNull(query.findInitial("tenant","app","other"));
        var r=query.findInitial("tenant","app","analysis");
        assertEquals(2,r.scorecardVersion()); assertEquals(56,r.creditScore()); assertEquals("FAIR",r.riskTier());
        assertEquals(1,r.statement().factors().size()); assertFalse(json.writeValueAsString(r).contains("private-row-id"));
        jdbc.update("UPDATE application_statement_analyses SET status='PROCESSING_FAILED'");
        assertNull(query.findInitial("tenant","app","analysis"));
        jdbc.update("UPDATE application_statement_analyses SET status='PASSED',provider='CLADFY'");
        assertNull(query.findInitial("tenant","app","analysis"));
    }
}
