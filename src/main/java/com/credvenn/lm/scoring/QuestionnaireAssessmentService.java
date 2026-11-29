package com.credvenn.lm.scoring;

import com.credvenn.lm.applicationvariable.ApplicationVariableDtos;
import com.credvenn.lm.applicationvariable.ApplicationVariableFieldType;
import com.credvenn.lm.common.exception.NotFoundException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Scores only the immutable configuration and answers captured for this tenant's assessment. */
@Service @RequiredArgsConstructor
public class QuestionnaireAssessmentService {
    private static final String CALCULATOR_VERSION = "questionnaire-v1";
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final QuestionnaireScoreCalculator calculator;

    @Transactional(propagation = Propagation.MANDATORY)
    public void calculateAndStore(String tenantId, String snapshotId) {
        var rows = jdbc.query("SELECT scorecard_snapshot_json, answers_snapshot_json FROM scoring_assessment_snapshots WHERE tenant_id = ? AND id = ? FOR UPDATE",
                (rs, n) -> new String[]{rs.getString(1), rs.getString(2)}, tenantId, snapshotId);
        if (rows.isEmpty()) throw new NotFoundException("Assessment snapshot not found");
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM scoring_questionnaire_results WHERE tenant_id = ? AND assessment_snapshot_id = ?",
                Integer.class, tenantId, snapshotId);
        if (exists != null && exists > 0) return;
        try {
            var snapshot = json.readValue(rows.get(0)[0], ScorecardDtos.Snapshot.class);
            List<ApplicationVariableDtos.AnswerResponse> answers = json.readValue(rows.get(0)[1], new TypeReference<>() {});
            var definitions = snapshot.questions().stream().collect(Collectors.toMap(ApplicationVariableDtos.DefinitionResponse::id, Function.identity()));
            var questions = new ArrayList<QuestionnaireScoreCalculator.Question>();
            for (var rule : snapshot.configuration().questions()) {
                var d = definitions.get(rule.definitionId());
                if (d == null) throw new IllegalStateException("Published scorecard question is missing from snapshot");
                var condition = rule.condition() == null ? null : new QuestionnaireScoreCalculator.Condition(rule.condition().questionCode(), rule.condition().applicableValues());
                var options = d.options().stream().map(o -> new QuestionnaireScoreCalculator.Option(o.value(), o.points())).toList();
                questions.add(new QuestionnaireScoreCalculator.Question(d.code(), d.definitionVersion(), d.required(), d.scoringWeight(),
                        d.fieldType() == ApplicationVariableFieldType.MULTI_SELECT, options, condition));
            }
            var answerSnapshots = answers.stream().filter(a -> definitions.containsKey(a.definitionId()))
                    .map(a -> new QuestionnaireScoreCalculator.Answer(definitions.get(a.definitionId()).code(), a.definitionVersion(),
                            a.selectedValues() == null ? List.of() : a.selectedValues().stream().map(ApplicationVariableDtos.Option::value).toList()))
                    .toList();
            var result = calculator.calculate(questions, answerSnapshots);
            jdbc.update("INSERT INTO scoring_questionnaire_results (tenant_id,assessment_snapshot_id,result_status,score,result_json,calculator_version,created_at) VALUES (?,?,?,?,?,?,CURRENT_TIMESTAMP)",
                    tenantId, snapshotId, result.status(), result.score(), json.writeValueAsString(result), CALCULATOR_VERSION);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("Invalid stored questionnaire assessment", ex);
        }
    }
}
