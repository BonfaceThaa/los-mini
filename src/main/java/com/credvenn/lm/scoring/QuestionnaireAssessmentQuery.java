package com.credvenn.lm.scoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Returns only component status, score and reasons; answer evidence remains internal. */
@Service @RequiredArgsConstructor
public class QuestionnaireAssessmentQuery {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public record Response(String status, BigDecimal score, List<String> reasonCodes) {}

    @Transactional(readOnly = true)
    public Response findInitial(String tenantId, String applicationId, String analysisId) {
        var rows = jdbc.query("""
                SELECT r.result_status, r.score, r.result_json
                FROM scoring_questionnaire_results r
                JOIN scoring_assessment_snapshots s ON s.tenant_id = r.tenant_id AND s.id = r.assessment_snapshot_id
                WHERE s.tenant_id = ? AND s.application_id = ? AND s.statement_analysis_id = ? AND s.request_key = ?
                """, (rs, n) -> new Object[]{rs.getString(1), rs.getBigDecimal(2), rs.getString(3)},
                tenantId, applicationId, analysisId, "initial:" + analysisId);
        if (rows.isEmpty()) return null;
        var row = rows.get(0);
        try {
            var result = json.readValue((String) row[2], QuestionnaireScoreCalculator.Result.class);
            return new Response((String) row[0], (BigDecimal) row[1], result.reasonCodes());
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("Stored questionnaire result is invalid", ex);
        }
    }
}
