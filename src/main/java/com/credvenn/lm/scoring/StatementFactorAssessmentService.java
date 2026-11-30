package com.credvenn.lm.scoring;

import com.credvenn.stmt.analyzer.core.AnalysisResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class StatementFactorAssessmentService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final StatementFactorCalculator calculator;
    private final StatementPolicyValidator validator;

    @Transactional(propagation = Propagation.MANDATORY)
    public void calculateAndStore(String tenantId, String snapshotId) {
        var rows = jdbc.query("""
                SELECT s.scorecard_snapshot_json, a.raw_provider_response
                FROM scoring_assessment_snapshots s
                JOIN application_statement_analyses a ON a.tenant_id=s.tenant_id AND a.id=s.statement_analysis_id
                    AND a.application_id=s.application_id
                WHERE s.tenant_id=? AND s.id=? FOR UPDATE
                """, (rs, n) -> new String[]{rs.getString(1), rs.getString(2)}, tenantId, snapshotId);
        if (rows.size() != 1) throw new IllegalStateException("Assessment extraction unavailable");
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM scoring_statement_results WHERE tenant_id=? AND assessment_snapshot_id=?", Integer.class, tenantId, snapshotId);
        if (exists != null && exists > 0) return;
        try {
            var policy = json.readValue(rows.get(0)[0], ScorecardDtos.Snapshot.class).configuration().statementPolicy();
            validator.validate(policy);
            var result = calculator.calculate(json.readValue(rows.get(0)[1], AnalysisResult.class), policy);
            jdbc.update("INSERT INTO scoring_statement_results (tenant_id,assessment_snapshot_id,result_status,score,result_json,extractor_version,created_at) VALUES (?,?,?,?,?,?,CURRENT_TIMESTAMP)",
                    tenantId, snapshotId, result.status(), result.score(), json.writeValueAsString(result), StatementFactorCalculator.VERSION);
        } catch (JsonProcessingException ex) { throw new IllegalStateException("Invalid stored statement assessment", ex); }
    }
}
