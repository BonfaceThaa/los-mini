package com.credvenn.lm.scoring;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Combines the stored, two-decimal component scores under the published scorecard. */
@Component
public class CombinedAssessmentCalculator {
    public static final String VERSION = "combined-score-v1";
    public record Component(String status, BigDecimal score) {}
    public record Result(String status, BigDecimal statementScore, BigDecimal questionnaireScore,
                         BigDecimal statementWeight, BigDecimal questionnaireWeight,
                         BigDecimal unroundedScore, Integer creditScore, String riskTier,
                         String recommendation, List<String> reasons, String calculatorVersion) {}

    public Result calculate(Component statement, Component questionnaire, ScorecardDtos.Draft policy) {
        if (policy == null || policy.statementWeight() == null || policy.questionnaireWeight() == null
                || policy.statementPolicy() == null || policy.statementPolicy().tiers() == null
                || policy.statementWeight().signum() < 0 || policy.questionnaireWeight().signum() < 0
                || policy.statementWeight().add(policy.questionnaireWeight()).compareTo(BigDecimal.valueOf(100)) != 0)
            throw new IllegalArgumentException("Invalid published scoring policy");
        var reasons = new ArrayList<String>();
        check(statement, "STATEMENT", reasons);
        check(questionnaire, "QUESTIONNAIRE", reasons);
        BigDecimal statementScore = statement == null ? null : statement.score();
        BigDecimal questionnaireScore = questionnaire == null ? null : questionnaire.score();
        if (!reasons.isEmpty()) return new Result("REVIEW", statementScore, questionnaireScore,
                policy.statementWeight(), policy.questionnaireWeight(), null, null, null, "REVIEW", List.copyOf(reasons), VERSION);
        BigDecimal raw = statementScore.multiply(policy.statementWeight()).add(questionnaireScore.multiply(policy.questionnaireWeight()))
                .divide(BigDecimal.valueOf(100));
        int rounded = raw.setScale(0, RoundingMode.HALF_UP).intValueExact();
        var matches = policy.statementPolicy().tiers().stream().filter(t -> rounded >= t.minimum() && rounded <= t.maximum()).toList();
        if (matches.size() != 1) throw new IllegalArgumentException("Published scorecard tier mapping is invalid");
        var tier = matches.getFirst();
        return new Result("COMPLETE", statementScore, questionnaireScore, policy.statementWeight(), policy.questionnaireWeight(),
                raw, rounded, tier.tier(), tier.recommendation(), List.of(), VERSION);
    }

    private void check(Component component, String name, List<String> reasons) {
        if (component == null) { reasons.add(name + "_COMPONENT_MISSING"); return; }
        if (!"COMPLETE".equals(component.status())) { reasons.add(name + "_COMPONENT_REQUIRES_REVIEW"); return; }
        if (component.score() == null || component.score().signum() < 0 || component.score().compareTo(BigDecimal.valueOf(100)) > 0)
            reasons.add(name + "_SCORE_UNAVAILABLE");
    }
}
