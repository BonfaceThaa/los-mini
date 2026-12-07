package com.credvenn.lm.statement;

import static org.junit.jupiter.api.Assertions.*;

import com.credvenn.stmt.analyzer.core.AnalysisInput;
import com.credvenn.stmt.analyzer.core.AnalysisResult;
import com.credvenn.stmt.analyzer.core.DefaultStatementAnalyzer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class InternalStatementResultMapperTest {
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());

    private AnalysisResult.MonthlyMetrics month(int month, String surplus, AnalysisResult.CoverageStatus coverage) {
        var status = coverage == AnalysisResult.CoverageStatus.COMPLETE ? AnalysisResult.Status.COMPLETE : AnalysisResult.Status.UNDETERMINED;
        return new AnalysisResult.MonthlyMetrics(java.time.YearMonth.of(2026, month), coverage, status,
                null, null, null, null, null, null, null, null,
                surplus == null ? null : new BigDecimal(surplus), null, null, null, List.of(), List.of());
    }
    private AnalysisResult result(List<AnalysisResult.MonthlyMetrics> months, List<AnalysisResult.Diagnostic> errors) {
        return new AnalysisResult("analysis-1", AnalysisResult.Status.COMPLETE_WITH_WARNINGS, null, "KES", List.of(),
                null, null, months, null, List.of(), errors, null, new AnalysisResult.Versions("p", "c", "m"));
    }
    @Test void repaymentCapacityUsesLowestHalfOfCompleteMonthsAndRoundsAtEnd() {
        var result = result(List.of(month(7,"22284.52",AnalysisResult.CoverageStatus.COMPLETE),
                month(8,"3934.47",AnalysisResult.CoverageStatus.COMPLETE), month(9,"6734.66",AnalysisResult.CoverageStatus.COMPLETE),
                month(10,"12923.05",AnalysisResult.CoverageStatus.COMPLETE), month(11,"24211.25",AnalysisResult.CoverageStatus.COMPLETE),
                month(12,null,AnalysisResult.CoverageStatus.PARTIAL)), List.of());
        var capacity = InternalStatementResultMapper.monthlyRepaymentCapacity(result);
        assertEquals(new BigDecimal("4718.44"), capacity.amount());
        assertEquals(new BigDecimal("7864.06"), capacity.averageSelectedSurplus());
        assertEquals(5, capacity.usableMonthCount());
        assertEquals(List.of(java.time.YearMonth.of(2026,8),java.time.YearMonth.of(2026,9),java.time.YearMonth.of(2026,10)),
                capacity.selectedMonths().stream().map(StatementDtos.RepaymentCapacityMonth::month).toList());
    }
    @Test void repaymentCapacityIsNotNegativeAndRequiresUsableReconciledMonths() {
        var months = List.of(month(1,"-10",AnalysisResult.CoverageStatus.COMPLETE), month(2,"30",AnalysisResult.CoverageStatus.COMPLETE));
        assertEquals(new BigDecimal("0.00"), InternalStatementResultMapper.monthlyRepaymentCapacity(result(months,List.of())).amount());
        assertNull(InternalStatementResultMapper.monthlyRepaymentCapacity(result(months,List.of(new AnalysisResult.Diagnostic("ERROR","",null,null)))));
        assertNull(InternalStatementResultMapper.monthlyRepaymentCapacity(result(List.of(month(1,null,AnalysisResult.CoverageStatus.PARTIAL)),List.of())));
    }

    @Test
    void readsPhaseThreeSnapshotAndMapsFinancialExample() throws Exception {
        AnalysisResult source;
        try (var pdf = getClass().getResourceAsStream("/fixtures/balance-example.pdf")) {
            source = new DefaultStatementAnalyzer().analyze(new AnalysisInput(pdf.readAllBytes(), null, "MPESA", "analysis-1"));
        }
        var analysis = new StatementAnalysis();
        ReflectionTestUtils.setField(analysis, "id", "analysis-1");
        analysis.setRawProviderResponse(json.writeValueAsString(source));
        AnalysisResult restored = InternalStatementResultMapper.read(json, analysis);
        var summary = InternalStatementResultMapper.statement(restored);
        assertEquals(new BigDecimal("32076.81"), summary.totalInflow());
        assertEquals(new BigDecimal("6600.00"), summary.totalOutflow());
        assertEquals(source.transactions().size(), summary.transactionCount());
        var month = InternalStatementResultMapper.monthlyMetrics(restored).getFirst();
        assertEquals(new BigDecimal("11900.00"), month.monthlyBalance());
        assertEquals(new BigDecimal("26476.81"), month.closingBalance());
        assertEquals(source.versions().parserVersion(), InternalStatementResultMapper.quality(restored).parserVersion());
        assertEquals("NOT_PERFORMED", InternalStatementResultMapper.quality(restored).runningBalanceCheck());
        assertEquals("MATCHED", InternalStatementResultMapper.quality(restored).printedTotalsCheck());
        assertEquals(source.transactions().size(), InternalStatementResultMapper.categories("analysis-1", restored).totalTransactionCount());
    }

    @Test
    void historicalWarningOnlySnapshotRetainsItsPolicy() {
        var result = new AnalysisResult("analysis-1", AnalysisResult.Status.COMPLETE_WITH_WARNINGS, null, "KES",
                List.of(), null, null, List.of(), null,
                List.of(new AnalysisResult.Diagnostic("RUNNING_BALANCE_WARNING_ONLY", "historical", null, null)),
                List.of(), null, new AnalysisResult.Versions("p", "c", "balance-v14"));
        assertEquals("WARNING_ONLY", InternalStatementResultMapper.quality(result).runningBalanceCheck());
    }

    @Test
    void categoriesIncludeAllTransactionsAndOnlyDebitRepaymentsInLenderTotals() {
        var txs = List.of(
                tx("1", "Loans", "Repayment", "DEBT_REPAYMENT", "MOGO", AnalysisResult.Direction.DEBIT, "100.00"),
                tx("2", "Loans", "Repayment", "DEBT_REPAYMENT", null, AnalysisResult.Direction.DEBIT, "50.00"),
                tx("3", "Loans", "Borrowing", "LOAN_DISBURSEMENT", "MOGO", AnalysisResult.Direction.CREDIT, "200.00"),
                tx("4", null, null, "OTHER", null, AnalysisResult.Direction.DEBIT, "10.00"));
        var result = new AnalysisResult("analysis-1", AnalysisResult.Status.UNDETERMINED, null, "KES", txs,
                null, null, List.of(), null, List.of(), List.of(), null, new AnalysisResult.Versions("p", "c", "m"));
        var categories = InternalStatementResultMapper.categories("analysis-1", result);
        assertEquals("HISTORICAL_POLICY", InternalStatementResultMapper.quality(result).runningBalanceCheck());
        assertEquals("UNKNOWN", InternalStatementResultMapper.quality(result).printedTotalsCheck());
        assertEquals(4, categories.totalTransactionCount());
        var loans = categories.categories().getFirst();
        assertEquals("Loans", loans.mainCategory());
        assertEquals(new BigDecimal("350.00"), loans.totalAmount());
        assertEquals(new BigDecimal("200.00"), loans.totalCredits());
        assertEquals(new BigDecimal("150.00"), loans.totalDebits());
        assertEquals(2, loans.loanRepaymentProviders().size());
        assertEquals("MOGO", loans.loanRepaymentProviders().getFirst().loanProvider());
        assertEquals(new BigDecimal("100.00"), loans.loanRepaymentProviders().getFirst().totalRepaid());
        assertEquals("Unidentified lender", loans.loanRepaymentProviders().get(1).loanProvider());
        assertEquals("Uncategorized", categories.categories().get(1).mainCategory());
        assertEquals("Uncategorized", categories.categories().get(1).subCategories().getFirst().subCategory());
    }

    @Test
    void rejectsWrongOrUnreadableSnapshotAndDoesNotExposeItsContents() throws Exception {
        var analysis = new StatementAnalysis();
        ReflectionTestUtils.setField(analysis, "id", "analysis-1");
        analysis.setRawProviderResponse("sensitive-invalid-json");
        var exception = assertThrows(IllegalStateException.class, () -> InternalStatementResultMapper.read(json, analysis));
        assertFalse(exception.toString().contains("sensitive-invalid-json"));
        assertNull(exception.getCause());
    }

    private AnalysisResult.NormalizedTransaction tx(String id, String main, String sub, String economic,
            String lender, AnalysisResult.Direction direction, String amount) {
        var classification = new AnalysisResult.Classification("TYPE", economic, AnalysisResult.BalanceEligibility.ELIGIBLE,
                AnalysisResult.ReceiptVerification.VERIFIED, "rule", "explanation", main, sub, null, null, lender);
        return new AnalysisResult.NormalizedTransaction(id, id, LocalDate.of(2026, 1, 1), null, direction,
                new BigDecimal(amount), "KES", "private", "private", null,
                new AnalysisResult.SourceProvenance(1, 1, "private"), classification);
    }
}
