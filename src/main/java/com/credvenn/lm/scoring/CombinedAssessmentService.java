package com.credvenn.lm.scoring;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Persists one combined outcome per immutable assessment; never changes workflow or billing. */
@Service @RequiredArgsConstructor
public class CombinedAssessmentService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final StatementPolicyValidator validator;
    private final CombinedAssessmentCalculator calculator;
    private record Inputs(String configuration, String statementStatus, BigDecimal statementScore,
                          String questionnaireStatus, BigDecimal questionnaireScore) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public void calculateAndStore(String tenantId, String snapshotId) {
        var rows = jdbc.query("""
                SELECT s.scorecard_snapshot_json, st.result_status, st.score, q.result_status, q.score
                FROM scoring_assessment_snapshots s
                LEFT JOIN scoring_statement_results st ON st.tenant_id=s.tenant_id AND st.assessment_snapshot_id=s.id
                LEFT JOIN scoring_questionnaire_results q ON q.tenant_id=s.tenant_id AND q.assessment_snapshot_id=s.id
                WHERE s.tenant_id=? AND s.id=? FOR UPDATE
                """, (rs, n) -> new Inputs(rs.getString(1),rs.getString(2),rs.getBigDecimal(3),rs.getString(4),rs.getBigDecimal(5)), tenantId, snapshotId);
        if (rows.size() != 1) throw new IllegalStateException("Assessment snapshot unavailable");
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM scoring_combined_results WHERE tenant_id=? AND assessment_snapshot_id=?", Integer.class, tenantId, snapshotId);
        if (exists != null && exists > 0) return;
        try {
            var row = rows.getFirst();
            var configuration = json.readValue(row.configuration(), ScorecardDtos.Snapshot.class).configuration();
            validator.validate(configuration.statementPolicy());
            var statement = row.statementStatus() == null ? null : new CombinedAssessmentCalculator.Component(row.statementStatus(),row.statementScore());
            var questionnaire = row.questionnaireStatus() == null ? null : new CombinedAssessmentCalculator.Component(row.questionnaireStatus(),row.questionnaireScore());
            var result = calculator.calculate(statement, questionnaire, configuration);
            jdbc.update("""
                    INSERT INTO scoring_combined_results (tenant_id,assessment_snapshot_id,result_status,statement_score,
                      questionnaire_score,unrounded_score,credit_score,risk_tier,recommendation,result_json,calculator_version,created_at)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP)
                    """, tenantId, snapshotId, result.status(), result.statementScore(), result.questionnaireScore(),
                    result.unroundedScore(), result.creditScore(), result.riskTier(), result.recommendation(),
                    json.writeValueAsString(result), CombinedAssessmentCalculator.VERSION);
        } catch (JsonProcessingException ex) { throw new IllegalStateException("Invalid stored scoring snapshot", ex); }
    }
}
