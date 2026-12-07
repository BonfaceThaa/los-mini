package com.credvenn.stmt.analyzer.tests;

import com.credvenn.stmt.analyzer.core.AnalysisResult.*;
import com.credvenn.stmt.analyzer.core.analysis.*;
import com.credvenn.stmt.analyzer.core.parsing.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class ReconciliationToleranceTest {
    private ParsedStatement unresolvedRows(int count, Direction direction) {
        var rows = new ArrayList<ParsedStatement.TransactionDraft>();
        for (int i = 0; i < count - 1; i++)
            rows.add(FinancialAnalysisTest.row("row" + i, "REF" + i, "2026-06-01", Direction.CREDIT,
                    "10.00", null, "Funds received from - SYN"));
        rows.add(FinancialAnalysisTest.row("unknown", "UNKNOWN", "2026-06-02", direction,
                "100.00", null, "Unrecognized transaction"));
        return FinancialAnalysisTest.statement(rows, new ParsedStatement.Summary(null, null,
                BigDecimal.valueOf((count - 1L) * 10 + (direction == Direction.CREDIT ? 100 : 0)),
                BigDecimal.valueOf(direction == Direction.DEBIT ? 100 : 0), count),
                new StatementPeriod(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
    }
    @ParameterizedTest @org.junit.jupiter.params.provider.EnumSource(Direction.class)
    void unresolvedRowsBelowThresholdRemainVisibleButAreExcludedFromSurplus(Direction direction) {
        var result = new StatementAnalysisPipeline().analyzeParsed(unresolvedRows(21, direction));
        var month = result.monthlyBreakdown().getFirst();
        assertEquals(Status.COMPLETE_WITH_WARNINGS, result.status());
        assertEquals(Status.COMPLETE_WITH_WARNINGS, month.status());
        FinancialAnalysisTest.amount("200", month.monthlyBalance());
        FinancialAnalysisTest.amount("100", direction == Direction.CREDIT ? month.unresolvedCredits() : month.unresolvedDebits());
        assertTrue(month.evidence().stream().anyMatch(e -> e.transactionId().equals("unknown") && e.role() == CalculationRole.UNRESOLVED));
        assertTrue(month.warnings().stream().anyMatch(w -> w.code().equals("UNRESOLVED_TRANSACTION_ELIGIBILITY") && "unknown".equals(w.transactionId())));
        assertTrue(result.warnings().stream().anyMatch(w -> w.code().equals("CLASSIFICATION_TOLERANCE_APPLIED")));
        assertEquals(21, result.transactions().size());
    }
    @Test void classificationThresholdIsStrictAndConfigurable() {
        assertEquals(Status.UNDETERMINED, new StatementAnalysisPipeline().analyzeParsed(unresolvedRows(20, Direction.DEBIT)).status());
        assertEquals(Status.UNDETERMINED, new StatementAnalysisPipeline(new StatementReconciler(new BigDecimal("4"))).analyzeParsed(unresolvedRows(21, Direction.DEBIT)).status());
        assertEquals(Status.COMPLETE_WITH_WARNINGS, new StatementAnalysisPipeline(new StatementReconciler(new BigDecimal("6"))).analyzeParsed(unresolvedRows(20, Direction.DEBIT)).status());
    }
    private ParsedStatement duplicateRows(int count, boolean mismatch) {
        var rows = new ArrayList<ParsedStatement.TransactionDraft>();
        for (int i = 0; i < count; i++)
            rows.add(FinancialAnalysisTest.row("row" + i, i == 1 ? "REF0" : "REF" + i,
                    "2026-06-01", Direction.CREDIT, "1.00", null, "Funds received from - SYN"));
        return FinancialAnalysisTest.statement(rows, new ParsedStatement.Summary(null, null,
                BigDecimal.valueOf(count + (mismatch ? 1 : 0)), BigDecimal.ZERO, count),
                new StatementPeriod(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
    }
    @Test void duplicateRowsBelowThresholdAreRetainedAndReported() {
        var result = new StatementAnalysisPipeline().analyzeParsed(duplicateRows(21, false));
        assertEquals(Status.COMPLETE_WITH_WARNINGS, result.status());
        assertEquals(21, result.transactions().size());
        assertTrue(result.reconciliationErrors().isEmpty());
        assertTrue(result.warnings().stream().anyMatch(w -> w.code().equals("DUPLICATE_REFERENCE") && w.transactionId().equals("row1")));
        assertTrue(result.warnings().stream().anyMatch(w -> w.code().equals("RECONCILIATION_TOLERANCE_APPLIED") && w.detail().contains("1 distinct rows out of 21")));
        assertEquals(Status.COMPLETE_WITH_WARNINGS, result.monthlyBreakdown().getFirst().status());
        FinancialAnalysisTest.amount("21", result.monthlyBreakdown().getFirst().monthlyBalance());
    }
    @Test void thresholdIsStrictConfigurableAndNeverOverridesTotalsErrors() {
        assertFalse(new StatementReconciler().reconcile(duplicateRows(20, false)).reconciled());
        assertFalse(new StatementReconciler(new BigDecimal("4")).reconcile(duplicateRows(21, false)).reconciled());
        assertTrue(new StatementReconciler(new BigDecimal("6")).reconcile(duplicateRows(20, false)).reconciled());
        assertFalse(new StatementReconciler(BigDecimal.ZERO).reconcile(duplicateRows(100, false)).reconciled());
        assertFalse(new StatementReconciler().reconcile(duplicateRows(21, true)).reconciled());
        assertThrows(IllegalArgumentException.class, () -> new StatementReconciler(new BigDecimal("101")));
    }
    private ParsedStatement statement(String gap, String mode) {
        var rows = new ArrayList<ParsedStatement.TransactionDraft>();
        rows.add(FinancialAnalysisTest.row("a", "A", "2026-06-01", Direction.CREDIT,
                "1000.00", "1000.00", mode.equals("unknown") ? "Unrecognized receipt" : "Funds received from - SYN"));
        rows.add(FinancialAnalysisTest.row("b", mode.equals("duplicate") ? "A" : "B", "2026-06-02", Direction.DEBIT,
                "100.00", new BigDecimal("900.00").subtract(new BigDecimal(gap)).toPlainString(), "Airtime Purchase"));
        if (mode.equals("two")) rows.add(FinancialAnalysisTest.row("c", "C", "2026-06-03", Direction.DEBIT,
                "10.00", "880.00", "Airtime Purchase"));
        return FinancialAnalysisTest.statement(rows, new ParsedStatement.Summary(null, null,
                new BigDecimal(mode.equals("totals") ? "999.00" : "1000.00"),
                new BigDecimal(mode.equals("two") ? "110.00" : "100.00"), rows.size()),
                new StatementPeriod(LocalDate.of(2026,6,mode.equals("partial") ? 2 : 1),LocalDate.of(2026,6,30)));
    }
    @ParameterizedTest @CsvSource({"100.00", "-100.00", "0.01"})
    void smallMismatchReturnsSurplusAndVisibleWarning(String gap) {
        var r = new StatementAnalysisPipeline().analyzeParsed(statement(gap,"normal"));
        assertEquals(Status.COMPLETE,r.status());
        assertTrue(r.reconciliationErrors().isEmpty());
        assertFalse(r.warnings().stream().anyMatch(w->w.code().equals("RUNNING_BALANCE_MISMATCH") && w.detail().contains("difference=")));
        var m=r.monthlyBreakdown().getFirst();
        assertEquals(Status.COMPLETE,m.status());
        FinancialAnalysisTest.amount("900.00",m.incomeCalculation().monthlySurplus());
        FinancialAnalysisTest.amount("900.00",r.monthlyAverages().averageMonthlyBalance());
        assertNull(m.closingBalance());
        assertEquals(2,r.transactions().size());
    }
    @Test void largeBalanceMismatchIsWarningWhenPrintedTotalsMatch() {
        var r = new StatementAnalysisPipeline().analyzeParsed(statement("5000.00", "normal"));
        assertEquals(Status.COMPLETE, r.status());
        assertTrue(r.reconciliationErrors().isEmpty());
        assertTrue(r.warnings().stream().anyMatch(w -> w.code().equals("PRINTED_TOTALS_MATCHED")));
        assertFalse(r.warnings().stream().anyMatch(w -> w.code().equals("RUNNING_BALANCE_MISMATCH")));
    }
    @ParameterizedTest @CsvSource({"100.00,duplicate", "100.00,totals"})
    void otherFailuresCannotBeTolerated(String gap,String mode) {
        var r=new StatementAnalysisPipeline().analyzeParsed(statement(gap,mode));
        assertEquals(Status.UNDETERMINED,r.status());
        assertFalse(r.reconciliationErrors().isEmpty());
        assertNull(r.monthlyBreakdown().getFirst().monthlyBalance());
    }
    @Test void configurableLimitsUseTotalAbsoluteDiscrepancy() {
        var p=statement("5.00","two");
        assertTrue(new StatementReconciler(2,new BigDecimal("10.00")).reconcile(p).reconciled());
        assertTrue(new StatementReconciler(2,new BigDecimal("9.99")).reconcile(p).reconciled());
        var noTotals=FinancialAnalysisTest.statement(p.transactions(),new ParsedStatement.Summary(null,null,null,null,3),p.period());
        assertFalse(new StatementReconciler(2,new BigDecimal("100.00")).reconcile(noTotals).reconciled());
    }
    @Test void knownOpeningCarriesCalculatedWalletBalanceDespiteIncorrectRows() {
        var p=statement("100.00","normal");
        var withOpening=FinancialAnalysisTest.statement(p.transactions(),new ParsedStatement.Summary(BigDecimal.ZERO,null,
                new BigDecimal("1000.00"),new BigDecimal("100.00"),2),p.period());
        var r=new StatementAnalysisPipeline().analyzeParsed(withOpening);
        assertEquals(Status.COMPLETE,r.status());
        FinancialAnalysisTest.amount("0.00", r.monthlyBreakdown().getFirst().openingBalance());
        FinancialAnalysisTest.amount("900.00", r.monthlyBreakdown().getFirst().closingBalance());
    }
    @Test void strictConfigurationAndPartialCoverageRemainBlocking() {
        assertTrue(new StatementReconciler(0,new BigDecimal("100.00")).reconcile(statement("100.00","normal")).reconciled());
        assertTrue(new StatementReconciler(1,BigDecimal.ZERO).reconcile(statement("100.00","normal")).reconciled());
        assertEquals(Status.UNDETERMINED,new StatementAnalysisPipeline().analyzeParsed(statement("100.00","partial")).status());
        assertThrows(IllegalArgumentException.class,()->new StatementReconciler(-1,BigDecimal.ONE));
    }
}
