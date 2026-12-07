package com.credvenn.lm.scoring;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tenant/application/analysis-scoped scoring summary; source rows and answers remain private. */
@Service @RequiredArgsConstructor
public class CombinedAssessmentQuery {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public record Factor(String code, BigDecimal measurement, BigDecimal points, BigDecimal weight,
                         boolean uncertain, List<String> reasons) {}
    public record StatementComponent(String status, BigDecimal score, List<String> usableMonths,
                                     List<String> excludedMonths, List<String> reasons, List<Factor> factors) {}
    public record Response(String status, int scorecardVersion, BigDecimal statementScore, BigDecimal questionnaireScore,
                           BigDecimal statementWeight, BigDecimal questionnaireWeight, BigDecimal unroundedScore,
                           Integer creditScore, String riskTier, String recommendation, List<String> reasons,
                           String calculatorVersion, Instant assessedAt, StatementComponent statement) {}
    private record Row(String combinedJson, String statementJson, int version, Instant assessedAt) {}

    @Transactional(readOnly = true)
    public Response findInitial(String tenantId, String applicationId, String analysisId) {
        var rows = jdbc.query("""
                SELECT r.result_json, st.result_json, v.version_number, r.created_at
                FROM scoring_combined_results r
                JOIN scoring_assessment_snapshots s ON s.tenant_id=r.tenant_id AND s.id=r.assessment_snapshot_id
                JOIN scoring_scorecard_versions v ON v.tenant_id=s.tenant_id AND v.id=s.scorecard_version_id
                LEFT JOIN scoring_statement_results st ON st.tenant_id=s.tenant_id AND st.assessment_snapshot_id=s.id
                JOIN application_statement_analyses a ON a.tenant_id=s.tenant_id AND a.application_id=s.application_id AND a.id=s.statement_analysis_id
                WHERE s.tenant_id=? AND s.application_id=? AND s.statement_analysis_id=? AND s.request_key=?
                  AND a.provider='INTERNAL_MPESA' AND a.status IN ('PASSED','FAILED','MANUAL_REVIEW_REQUIRED')
                """, (rs,n) -> new Row(rs.getString(1),rs.getString(2),rs.getInt(3),rs.getTimestamp(4).toInstant()),
                tenantId, applicationId, analysisId, "initial:" + analysisId);
        if (rows.isEmpty()) return null;
        try {
            var row=rows.getFirst();
            var result=json.readValue(row.combinedJson(),CombinedAssessmentCalculator.Result.class);
            StatementComponent statement=null;
            if (row.statementJson()!=null) {
                var details=json.readValue(row.statementJson(),StatementFactorCalculator.Result.class);
                var factors=details.factors().stream().map(f -> new Factor(f.code(),f.measurement(),f.points(),f.weight(),f.uncertain(),f.reasons())).toList();
                statement=new StatementComponent(details.status(),details.score(),details.usableMonths(),details.excludedMonths(),details.reasons(),factors);
            }
            return new Response(result.status(),row.version(),result.statementScore(),result.questionnaireScore(),
                    result.statementWeight(),result.questionnaireWeight(),result.unroundedScore(),result.creditScore(),
                    result.riskTier(),result.recommendation(),result.reasons(),result.calculatorVersion(),row.assessedAt(),statement);
        } catch (JsonProcessingException ex) { throw new IllegalStateException("Stored combined assessment is invalid",ex); }
    }
}
