package com.credvenn.lm.scoring;

import static org.junit.jupiter.api.Assertions.*;
import com.credvenn.stmt.analyzer.core.AnalysisResult;
import com.credvenn.stmt.analyzer.core.AnalysisResult.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class StatementFactorCalculatorTest {
    private final StatementFactorCalculator calculator = new StatementFactorCalculator();
    private static BigDecimal n(int value) { return BigDecimal.valueOf(value); }
    private MonthlyMetrics month(int month, CoverageStatus coverage, Status status) {
        return new MonthlyMetrics(YearMonth.of(2026, month), coverage, status, n(0), n(0), n(0), n(100), n(20), n(0), n(0), n(0),
                status == Status.UNDETERMINED ? null : n(80), n(0), n(0), n(0), List.of(), List.of());
    }
    private NormalizedTransaction transaction(String id, int month, String narration, Direction direction, String type, String provider, BalanceEligibility eligibility) {
        return new NormalizedTransaction(id, id, LocalDate.of(2026, month, 3), null, direction, n(1), "KES", narration, narration, n(1),
                new SourceProvenance(1, 1, ""), new Classification(type, "", eligibility, ReceiptVerification.NOT_APPLICABLE, "", "", "", "", "", "", provider));
    }
    private ScorecardDtos.StatementPolicy policy(boolean debt) {
        var factors = new ArrayList<ScorecardDtos.StatementFactor>();
        for (String code : List.of("DEPOSIT_COUNT", "WITHDRAWAL_COUNT", "MONTHLY_SURPLUS", "TRANSACTION_COUNT", "FULIZA_DISBURSEMENT_COUNT"))
            factors.add(new ScorecardDtos.StatementFactor(code, true, n(1), null, List.of(new ScorecardDtos.FactorBand(code.equals("MONTHLY_SURPLUS") ? null : n(0), null, n(80)))));
        if (debt) factors.add(new ScorecardDtos.StatementFactor("DEBT_PAYMENTS", true, n(1), "PERCENT_ELIGIBLE_INFLOWS", List.of(new ScorecardDtos.FactorBand(n(0), null, n(80)))));
        return new ScorecardDtos.StatementPolicy(4, n(10), factors, List.of());
    }
    private AnalysisResult result(List<MonthlyMetrics> months, List<NormalizedTransaction> transactions, List<Diagnostic> errors) {
        return new AnalysisResult("test", Status.COMPLETE, new StatementPeriod(LocalDate.of(2026,1,1), LocalDate.of(2026,5,31)), "KES", transactions,
                n(1), n(1), months, null, List.of(), errors, BigDecimal.ONE, new Versions("parser", "classifier", "metric"));
    }
    @Test void countsOnlyCompleteMonthsAndScoresDebtRatio() {
        var months = List.of(month(1,CoverageStatus.COMPLETE,Status.COMPLETE), month(2,CoverageStatus.COMPLETE,Status.COMPLETE),
                month(3,CoverageStatus.COMPLETE,Status.COMPLETE), month(4,CoverageStatus.COMPLETE,Status.COMPLETE), month(5,CoverageStatus.PARTIAL,Status.COMPLETE));
        var transactions = List.of(transaction("deposit",1,"Deposit of Funds",Direction.CREDIT,"",null,BalanceEligibility.ELIGIBLE),
                transaction("withdraw",2,"Customer Withdrawal At Agent",Direction.DEBIT,"",null,BalanceEligibility.ELIGIBLE),
                transaction("fuliza",3,"Overdraft",Direction.CREDIT,"OVERDRAFT_DISBURSEMENT","Fuliza",BalanceEligibility.INELIGIBLE),
                transaction("partial",5,"Deposit of Funds",Direction.CREDIT,"",null,BalanceEligibility.ELIGIBLE));
        var r = calculator.calculate(result(months, transactions, List.of()), policy(true));
        assertEquals("COMPLETE", r.status()); assertEquals(new BigDecimal("80.00"), r.score());
        assertEquals(4, r.usableMonths().size()); assertEquals(1, r.excludedMonths().size());
        assertEquals(0, new BigDecimal("0.25").compareTo(r.factors().get(0).measurement()));
        assertEquals(List.of("fuliza"), r.factors().get(4).evidence());
        assertEquals(0, n(20).compareTo(r.factors().get(5).measurement()));
    }
    @Test void insufficientAndUnreconciledMonthsRequireReview() {
        var months = List.of(month(1,CoverageStatus.COMPLETE,Status.COMPLETE), month(2,CoverageStatus.COMPLETE,Status.COMPLETE),
                month(3,CoverageStatus.COMPLETE,Status.COMPLETE), month(4,CoverageStatus.COMPLETE,Status.UNDETERMINED));
        var r = calculator.calculate(result(months, List.of(), List.of()), policy(false));
        assertEquals("REVIEW", r.status()); assertNull(r.score()); assertTrue(r.reasons().contains("INSUFFICIENT_USABLE_MONTHS"));
        var broken = calculator.calculate(result(months, List.of(), List.of(new Diagnostic("DUPLICATE_REFERENCE", "", null, null))), policy(false));
        assertTrue(broken.reasons().contains("STATEMENT_NOT_RECONCILED")); assertEquals(0, broken.usableMonths().size());
    }
    @Test void uncertainClassificationUsesConfiguredLowPoints() {
        var months = List.of(month(1,CoverageStatus.COMPLETE,Status.COMPLETE), month(2,CoverageStatus.COMPLETE,Status.COMPLETE),
                month(3,CoverageStatus.COMPLETE,Status.COMPLETE), month(4,CoverageStatus.COMPLETE,Status.COMPLETE), month(5,CoverageStatus.PARTIAL,Status.COMPLETE));
        var unknown = transaction("uncertain", 1, "unknown", Direction.CREDIT, "UNKNOWN", null, BalanceEligibility.UNDETERMINED);
        var r = calculator.calculate(result(months, List.of(unknown), List.of()), policy(false));
        assertEquals("COMPLETE", r.status());
        assertEquals(0, n(10).compareTo(r.factors().get(4).points()));
        assertTrue(r.factors().get(4).reasons().contains("UNCERTAIN_CLASSIFICATION"));
        assertEquals(new BigDecimal("66.00"), r.score());
    }
}
