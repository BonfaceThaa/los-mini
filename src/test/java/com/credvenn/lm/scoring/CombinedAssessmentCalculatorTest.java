package com.credvenn.lm.scoring;

import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CombinedAssessmentCalculatorTest {
    private final CombinedAssessmentCalculator calculator = new CombinedAssessmentCalculator();
    static BigDecimal n(String n) { return new BigDecimal(n); }
    static ScorecardDtos.Draft policy() {
        var tiers = List.of(new ScorecardDtos.Tier("VERY POOR",0,39,"DECLINE"), new ScorecardDtos.Tier("POOR",40,54,"DECLINE"),
                new ScorecardDtos.Tier("FAIR",55,69,"REVIEW"), new ScorecardDtos.Tier("GOOD",70,84,"APPROVE"),
                new ScorecardDtos.Tier("EXCELLENT",85,100,"APPROVE"));
        var factors = List.of("DEPOSIT_COUNT","WITHDRAWAL_COUNT","MONTHLY_SURPLUS","TRANSACTION_COUNT","FULIZA_DISBURSEMENT_COUNT").stream()
                .map(code -> new ScorecardDtos.StatementFactor(code,true,n("1"),null,
                        List.of(new ScorecardDtos.FactorBand(code.equals("MONTHLY_SURPLUS") ? null : n("0"),null,n("50"))))).toList();
        return new ScorecardDtos.Draft(n("60"),n("40"),List.of(),new ScorecardDtos.StatementPolicy(4,n("10"),factors,tiers));
    }
    private CombinedAssessmentCalculator.Component complete(String score) { return new CombinedAssessmentCalculator.Component("COMPLETE",n(score)); }
    @ParameterizedTest @CsvSource({"0,VERY POOR,DECLINE", "39,VERY POOR,DECLINE", "40,POOR,DECLINE", "54,POOR,DECLINE",
            "55,FAIR,REVIEW", "69,FAIR,REVIEW", "70,GOOD,APPROVE", "84,GOOD,APPROVE", "85,EXCELLENT,APPROVE", "100,EXCELLENT,APPROVE"})
    void mapsAllTierBoundaries(String score, String tier, String recommendation) {
        var result=calculator.calculate(complete(score),complete(score),policy());
        assertEquals(Integer.valueOf(score),result.creditScore()); assertEquals(tier,result.riskTier()); assertEquals(recommendation,result.recommendation());
    }
    @Test void weightsComponentsAndRoundsOnlyFinalCombinationHalfUp() {
        var example=calculator.calculate(complete("70.00"),complete("80.00"),policy());
        assertEquals(74,example.creditScore()); assertEquals(0,n("74").compareTo(example.unroundedScore()));
        var below=calculator.calculate(complete("84.49"),complete("84.49"),policy());
        var at=calculator.calculate(complete("84.50"),complete("84.50"),policy());
        assertEquals(84,below.creditScore()); assertEquals("GOOD",below.riskTier());
        assertEquals(85,at.creditScore()); assertEquals("EXCELLENT",at.riskTier());
    }
    @Test void missingOrReviewComponentsNeverProduceScore() {
        var missing=calculator.calculate(null,complete("80"),policy());
        assertEquals("REVIEW",missing.recommendation()); assertNull(missing.creditScore()); assertNull(missing.riskTier());
        assertTrue(missing.reasons().contains("STATEMENT_COMPONENT_MISSING"));
        var incomplete=calculator.calculate(complete("50"),new CombinedAssessmentCalculator.Component("REVIEW",null),policy());
        assertEquals("REVIEW",incomplete.status()); assertNull(incomplete.unroundedScore());
        assertTrue(incomplete.reasons().contains("QUESTIONNAIRE_COMPONENT_REQUIRES_REVIEW"));
        assertTrue(calculator.calculate(complete("101"),complete("20"),policy()).reasons().contains("STATEMENT_SCORE_UNAVAILABLE"));
    }
    @Test void invalidWeightsAndOverlappingTiersAreRejected() {
        var p=policy();
        assertThrows(IllegalArgumentException.class,()->calculator.calculate(complete("50"),complete("50"),new ScorecardDtos.Draft(n("60"),n("30"),List.of(),p.statementPolicy())));
        var bad=new ScorecardDtos.StatementPolicy(4,n("10"),p.statementPolicy().factors(),List.of(new ScorecardDtos.Tier("BAD",0,100,"APPROVE"),new ScorecardDtos.Tier("BAD2",0,100,"APPROVE")));
        assertThrows(IllegalArgumentException.class,()->calculator.calculate(complete("50"),complete("50"),new ScorecardDtos.Draft(n("60"),n("40"),List.of(),bad)));
    }
}
