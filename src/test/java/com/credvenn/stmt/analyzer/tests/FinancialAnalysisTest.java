package com.credvenn.stmt.analyzer.tests;

import com.credvenn.stmt.analyzer.core.*;
import com.credvenn.stmt.analyzer.core.AnalysisResult.*;
import com.credvenn.stmt.analyzer.core.analysis.*;
import com.credvenn.stmt.analyzer.core.parsing.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class FinancialAnalysisTest {
    @Test void airtimeSaleAndCommissionContributeToMonthlySurplus() {
        var rows = List.of(
                row("sale", "SALE", "2026-11-01", Direction.DEBIT, "500", null,
                        "Small Business Sell Airtime to - 254791***144"),
                row("commission", "COMMISSION", "2026-11-02", Direction.CREDIT, "25", null,
                        "Small Business Sell Airtime Commission paid by - 0703***230 SYN"));
        var parsed = statement(rows, new ParsedStatement.Summary(null, null, new BigDecimal("25"), new BigDecimal("500"), 2),
                new StatementPeriod(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)));
        var month = new StatementAnalysisPipeline().analyzeParsed(parsed).monthlyBreakdown().getFirst();
        assertEquals(Status.COMPLETE, month.status());
        amount("25", month.eligibleInflows());
        amount("500", month.eligibleSpending());
        amount("-475", month.monthlyBalance());
    }
    @Test void internationalTransferIsIncludedInMonthlySurplus() {
        var rows = List.of(
                row("remittance", "REF", "2026-06-01", Direction.CREDIT, "3000", null,
                        "Receive International Transfer From 4020383 - EQUITY BANK IMT B2C ACCOUNT"),
                row("purchase", "BUY", "2026-06-02", Direction.DEBIT, "500", null, "Airtime Purchase"));
        var parsed = statement(rows, new ParsedStatement.Summary(null, null, new BigDecimal("3000"), new BigDecimal("500"), 2),
                new StatementPeriod(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
        var month = new StatementAnalysisPipeline().analyzeParsed(parsed).monthlyBreakdown().getFirst();
        assertEquals(Status.COMPLETE, month.status());
        amount("3000", month.eligibleInflows());
        amount("2500", month.monthlyBalance());
        assertTrue(month.evidence().stream().anyMatch(e -> e.transactionId().equals("remittance") && e.role() == CalculationRole.INFLOW));
    }
    @Test void globalPayHoldIsReportedButExcludedFromSurplus() {
        var rows = List.of(
                row("income", "IN", "2026-06-01", Direction.CREDIT, "100", null, "Funds received from SYN"),
                row("hold", "HOLD", "2026-06-02", Direction.DEBIT, "25", null,
                        "Card Pay Bill Online to 903470 - M-PESA GlobalPay Acc. CONTABO* HOLD ONLY"));
        var parsed = statement(rows, new ParsedStatement.Summary(null, null, new BigDecimal("100"), new BigDecimal("25"), 2),
                new StatementPeriod(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
        var month = new StatementAnalysisPipeline().analyzeParsed(parsed).monthlyBreakdown().getFirst();
        assertEquals(Status.COMPLETE, month.status());
        amount("25", month.totalDebits());
        amount("25", month.excludedDebits());
        amount("100", month.monthlyBalance());
        assertTrue(month.evidence().stream().anyMatch(e -> e.transactionId().equals("hold") && e.role() == CalculationRole.EXCLUDED));
    }
    @Test void savingsContributionReducesOnlySurplusAfterSavings() {
        var rows = List.of(
                row("income", "IN", "2026-06-01", Direction.CREDIT, "100", null, "Funds received from - SYN"),
                row("savings", "SAVE", "2026-06-02", Direction.DEBIT, "25", null, "Savings Contribution"));
        var parsed = statement(rows, new ParsedStatement.Summary(null, null, new BigDecimal("100"), new BigDecimal("25"), 2),
                new StatementPeriod(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
        var calculation = new StatementAnalysisPipeline().analyzeParsed(parsed).monthlyBreakdown().getFirst().incomeCalculation();
        amount("25", calculation.savingsTotal());
        amount("100", calculation.monthlySurplusBeforeSavings());
        amount("75", calculation.monthlySurplusAfterSavings());
    }
    @Test void octoberBusinessRulesPreserveRowsAndExcludeInternalTransfersAndRequestedCharge() {
        var rows = List.of(
                row("income1", "A", "2026-10-01", Direction.CREDIT, "220", null, "Small Business Payment to Customer via OD from - SYN"),
                row("charge", "B", "2026-10-02", Direction.DEBIT, "1", null, "FI Organization Savings Clent Check Credit Limit Charge"),
                row("income2", "C", "2026-10-03", Direction.CREDIT, "50", null, "Small Business Transfer to Other Small Business from - SYN"),
                row("airtime", "D", "2026-10-04", Direction.DEBIT, "20", null, "Small Business Buy Airtime for Self - SYN"),
                row("transfer-in", "E", "2026-10-05", Direction.CREDIT, "900", null, "Small Business Withdrawal from Business Account to MPESA Account by - SYN"),
                row("transfer-out", "F", "2026-10-06", Direction.DEBIT, "900", null, "Small Business Withdrawal from Business Account to MPESA Account by - SYN"),
                row("income3", "G", "2026-10-07", Direction.CREDIT, "100", null, "Customer Send Money to Micro SME Business received from - SYN"));
        var parsed = statement(rows, new ParsedStatement.Summary(null, null, new BigDecimal("1270"), new BigDecimal("921"), 7),
                new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)));
        var result = new StatementAnalysisPipeline().analyzeParsed(parsed);
        var month = result.monthlyBreakdown().getFirst();
        assertEquals(Status.COMPLETE, month.status());
        assertEquals(7, result.transactions().size());
        amount("1270", month.totalCredits());
        amount("921", month.totalDebits());
        amount("370", month.eligibleInflows());
        amount("20", month.eligibleSpending());
        amount("900", month.excludedCredits());
        amount("901", month.excludedDebits());
        amount("350", month.monthlyBalance());
    }
    @Test void ziidiInvestmentIsReportedAsSavingsAndExcludedFromSurplus() {
        var rows = List.of(
                row("income", "IN", "2026-06-01", Direction.CREDIT, "10000.00", null, "Funds received from - SYN"),
                row("savings", "SAVE", "2026-06-03", Direction.DEBIT, "5500.00", null,
                        "Unit Trust Invest To 4145555 - ZIIDI MMF by M-PESA\\UnitTrust"));
        var parsed = statement(rows, new ParsedStatement.Summary(null, null, new BigDecimal("10000.00"), new BigDecimal("5500.00"), 2),
                new StatementPeriod(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
        var result = new StatementAnalysisPipeline().analyzeParsed(parsed);
        var month = result.monthlyBreakdown().getFirst();
        assertEquals(Status.COMPLETE, month.status());
        amount("5500.00", month.totalDebits());
        amount("5500.00", month.excludedDebits());
        amount("0.00", month.eligibleSpending());
        amount("10000.00", month.monthlyBalance());
        amount("5500.00", month.incomeCalculation().savingsTotal());
        amount("10000.00", month.incomeCalculation().monthlySurplusBeforeSavings());
        amount("4500.00", month.incomeCalculation().monthlySurplusAfterSavings());
    }
    @Test void savingsTransfersDoNotAffectSurplusWhileSmallBusinessReceiptIsIncluded() {
        var rows = List.of(
                row("a", "A", "2026-10-01", Direction.CREDIT, "100.00", null, "Small Business Payment to Customer via API from - SYN"),
                row("b", "B", "2026-10-02", Direction.CREDIT, "50.00", null, "KCB M-PESA Withdraw"),
                row("c", "C", "2026-10-03", Direction.CREDIT, "40.00", null, "M-Shwari Withdraw"),
                row("d", "D", "2026-10-04", Direction.DEBIT, "30.00", null, "KCB M-PESA Deposit"),
                row("e", "E", "2026-10-05", Direction.DEBIT, "20.00", null, "M-Shwari Deposit"));
        var parsed = statement(rows, new ParsedStatement.Summary(null, null, new BigDecimal("190.00"), new BigDecimal("50.00"), 5),
                new StatementPeriod(LocalDate.of(2026,10,1), LocalDate.of(2026,10,31)));
        var result = new StatementAnalysisPipeline().analyzeParsed(parsed);
        assertTrue(result.reconciliationErrors().isEmpty());
        var month = result.monthlyBreakdown().getFirst();
        assertEquals(Status.COMPLETE, month.status());
        amount("100.00", month.eligibleInflows());
        amount("90.00", month.excludedCredits());
        amount("50.00", month.excludedDebits());
        amount("100.00", month.monthlyBalance());
        amount("50.00", month.incomeCalculation().savingsTotal());
        amount("50.00", month.incomeCalculation().monthlySurplusAfterSavings());
        assertEquals(5, result.transactions().size());
    }
    static AnalysisResult analyze(String scenario) throws Exception {
        return new DefaultStatementAnalyzer().analyze(new AnalysisInput(
                StatementPdfFixtures.financial(scenario), null, "MPESA", "finance-test"));
    }
    static void amount(String expected, BigDecimal actual) {
        assertNotNull(actual); assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }
    @Test
    void committedPdfMatchesIndependentMetricOracle() throws Exception {
        try (var pdf = getClass().getResourceAsStream("/fixtures/balance-example.pdf");
                var expected = getClass().getResourceAsStream("/fixtures/balance-example.expected.json")) {
            assertNotNull(pdf); assertNotNull(expected);
            var result = new DefaultStatementAnalyzer().analyze(new AnalysisInput(pdf.readAllBytes(), null, "MPESA", "oracle"));
            assertEquals(new String(expected.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).strip(),
                    AnalysisSmokeRunner.metricsProjection(result));
        }
    }
    @Test
    void completePdfRunsThroughProductionEntryPointAndMatchesWorkedExample() throws Exception {
        var result = analyze("complete");
        assertEquals(Status.COMPLETE, result.status()); assertEquals("finance-test", result.correlationId());
        assertEquals(9, result.transactions().size()); assertTrue(result.reconciliationErrors().isEmpty());
        amount("32076.81", result.totalInflow()); amount("6600.00", result.totalOutflow());
        var month = result.monthlyBreakdown().getFirst();
        amount("18500.00", month.eligibleInflows()); amount("18500.00", month.verifiedInflows());
        amount("3000.00", month.eligibleDebtPayments()); amount("3600.00", month.eligibleSpending());
        amount("13576.81", month.excludedCredits()); amount("11900.00", month.monthlyBalance());
        amount("25476.81", month.netCashMovement()); amount("1000.00", month.openingBalance());
        amount("26476.81", month.closingBalance());
        assertEquals(9, month.evidence().size());
        assertEquals(1, month.evidence().stream().filter(e -> e.role() == CalculationRole.DEBT_PAYMENT).count());
        assertEquals(4, month.evidence().stream().filter(e -> e.role() == CalculationRole.SPENDING).count());
        assertEquals(1, result.monthlyAverages().completeMonthCount());
        amount("11900.00", result.monthlyAverages().averageMonthlyBalance());
        assertEquals("balance-v16", result.versions().metricPolicyVersion());
        assertFalse(result.transactions().getFirst().source().sourceLines().isEmpty());
    }
    @ParameterizedTest
    @CsvSource({"duplicate,DUPLICATE_REFERENCE", "missing-row,TRANSACTION_COUNT_MISMATCH",
        "totals-mismatch,CREDIT_TOTAL_MISMATCH"})
    void inconsistentStatementsNeverProduceFinalBalance(String scenario, String code) throws Exception {
        var result = analyze(scenario);
        assertEquals(Status.UNDETERMINED, result.status());
        assertTrue(result.reconciliationErrors().stream().anyMatch(e -> e.code().equals(code)));
        assertNull(result.monthlyBreakdown().getFirst().monthlyBalance());
        assertNull(result.monthlyBreakdown().getFirst().closingBalance());
        assertEquals(0, result.monthlyAverages().completeMonthCount());
        if (scenario.equals("duplicate")) assertEquals(9, result.transactions().size());
    }
    @Test
    void partialCoverageAndUnknownTypesAreNotZero() throws Exception {
        var partial = analyze("partial");
        assertEquals(CoverageStatus.PARTIAL, partial.monthlyBreakdown().getFirst().coverageStatus());
        assertNull(partial.monthlyBreakdown().getFirst().monthlyBalance());
        assertEquals(0, partial.monthlyAverages().completeMonthCount());
        var unknown = analyze("unknown");
        assertEquals(Status.UNDETERMINED, unknown.status());
        assertNull(unknown.monthlyBreakdown().getFirst().monthlyBalance());
        amount("13500.00", unknown.monthlyBreakdown().getFirst().unresolvedCredits());
        assertEquals(CalculationRole.UNRESOLVED, unknown.monthlyBreakdown().getFirst().evidence().getFirst().role());
        // Reconciled all-entry averages remain valid; eligible-income averages do not.
        amount("32076.81", unknown.monthlyAverages().averageInflow());
        assertNull(unknown.monthlyAverages().averageMonthlyBalance());
    }
    @Test
    void missingOpeningAndMissingRowBalancesHaveDifferentMeanings() throws Exception {
        var noOpening = analyze("no-opening");
        assertEquals(Status.COMPLETE, noOpening.status());
        assertNull(noOpening.monthlyBreakdown().getFirst().closingBalance());
        assertNull(noOpening.monthlyBreakdown().getFirst().openingBalance());
        amount("11900.00", noOpening.monthlyBreakdown().getFirst().monthlyBalance());
        assertEquals(Status.COMPLETE, analyze("missing-balances").status());
    }
    @ParameterizedTest
    @CsvSource({"negative,-7600.00", "zero,0.00"})
    void negativeAndZeroPolicyBalancesRemainExact(String scenario, String expected) throws Exception {
        amount(expected, analyze(scenario).monthlyBreakdown().getFirst().monthlyBalance());
    }
    @Test
    void calendarMonthsAndZeroActivityAreNeverNettedTogether() throws Exception {
        var result = analyze("cross-month");
        assertEquals(7, result.monthlyBreakdown().size());
        amount("-6600.00", result.monthlyBreakdown().getFirst().monthlyBalance());
        var october = result.monthlyBreakdown().stream().filter(m -> m.month().equals(YearMonth.of(2026, 10))).findFirst().orElseThrow();
        amount("18500.00", october.monthlyBalance()); amount("0.00", october.eligibleDebtPayments());
        amount("0.00", result.monthlyBreakdown().get(1).monthlyBalance());
        assertEquals(7, result.monthlyAverages().completeMonthCount());
        amount("1700.00", result.monthlyAverages().averageMonthlyBalance());
        var twoMonths = analyze("zero-month");
        assertEquals(2, twoMonths.monthlyAverages().completeMonthCount());
        amount("5950.00", twoMonths.monthlyAverages().averageMonthlyBalance());
    }

    static ParsedStatement statement(List<ParsedStatement.TransactionDraft> rows, ParsedStatement.Summary summary,
            StatementPeriod period) {
        return new ParsedStatement("unit-finance", MpesaTableParser.VERSION, ParsedStatement.Status.PARSED,
                period, "KES", rows, List.of(), List.of(), summary);
    }
    static ParsedStatement.TransactionDraft row(String key, String ref, String date, Direction direction,
            String amount, String balance, String narration) {
        return new ParsedStatement.TransactionDraft(key, ref, LocalDate.parse(date), null, direction,
                new BigDecimal(amount), "KES", narration, narration.toUpperCase(Locale.ROOT), "Completed",
                balance == null ? null : new BigDecimal(balance),
                List.of(new ParsedStatement.SourceLine(1, 1, "synthetic", 20, 20, 100, 8)));
    }
    @Test
    void noEvidenceBlocksFinalizationButEqualRealPaymentsSurvive() {
        var rows = List.of(row("one", "A", "2026-10-01", Direction.CREDIT, "100.00", null, "Funds received from - SYN"),
                row("two", "B", "2026-10-02", Direction.CREDIT, "100.00", null, "Funds received from - SYN"));
        var period = new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31));
        var parsed = statement(rows, new ParsedStatement.Summary(null, null, null, null, null), period);
        var result = new StatementAnalysisPipeline().analyzeParsed(parsed);
        assertEquals(2, result.transactions().size()); assertNull(result.monthlyBreakdown().getFirst().monthlyBalance());
        assertTrue(result.warnings().stream().anyMatch(w -> w.code().equals("INSUFFICIENT_RECONCILIATION_EVIDENCE")));
        parsed = statement(rows, new ParsedStatement.Summary(null, null, new BigDecimal("200.00"), BigDecimal.ZERO, 2), period);
        result = new StatementAnalysisPipeline().analyzeParsed(parsed);
        assertEquals(Status.COMPLETE, result.status()); amount("200.00", result.monthlyBreakdown().getFirst().monthlyBalance());
    }
    @Test
    void zeroActivityAndMonthResourceLimitAreExplicit() {
        var period = new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31));
        var parsed = statement(List.of(), new ParsedStatement.Summary(BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, 0), period);
        var result = new StatementAnalysisPipeline().analyzeParsed(parsed);
        assertEquals(Status.COMPLETE, result.status()); amount("0.00", result.monthlyBreakdown().getFirst().monthlyBalance());
        amount("10.00", result.monthlyBreakdown().getFirst().closingBalance());
        var longPeriod = statement(List.of(), parsed.summary(),
                new StatementPeriod(LocalDate.of(2000, 1, 1), LocalDate.of(2026, 10, 31)));
        assertEquals(ProcessingErrorCode.RESOURCE_LIMIT_EXCEEDED,
                assertThrows(AnalysisProcessingException.class, () -> new StatementAnalysisPipeline().analyzeParsed(longPeriod)).code());
    }
    @Test
    void balanceChainCanReconcileWithoutSummaryAndAveragesRoundHalfUp() {
        var rows = List.of(row("one", null, "2026-10-05", Direction.CREDIT, "100.01", "100.01", "Funds received from - SYN"));
        var parsed = statement(rows, new ParsedStatement.Summary(BigDecimal.ZERO, null, null, null, null),
                new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31)));
        var result = new StatementAnalysisPipeline().analyzeParsed(parsed);
        assertEquals(Status.UNDETERMINED, result.status());
        assertEquals(0, result.monthlyAverages().completeMonthCount());
        assertTrue(result.warnings().stream().anyMatch(w -> w.code().equals("PRINTED_TOTALS_UNAVAILABLE")));
    }
    @Test
    void missingReferencesDoNotCollapseRowsButDuplicateSourceKeysFail() {
        var rows = List.of(row("one", null, "2026-10-01", Direction.CREDIT, "100.00", "100.00", "Funds received from - SYN"),
                row("two", null, "2026-10-02", Direction.CREDIT, "100.00", "200.00", "Funds received from - SYN"));
        var period = new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31));
        var summary = new ParsedStatement.Summary(BigDecimal.ZERO, new BigDecimal("200.00"), new BigDecimal("200.00"), BigDecimal.ZERO, 2);
        var result = new StatementAnalysisPipeline().analyzeParsed(statement(rows, summary, period));
        assertEquals(Status.COMPLETE, result.status()); assertEquals(2, result.transactions().size());
        var duplicate = statement(List.of(rows.getFirst(), rows.getFirst()), summary, period);
        assertTrue(new StatementReconciler().reconcile(duplicate).errors().stream().anyMatch(e -> e.code().equals("DUPLICATE_SOURCE_ROW")));
    }
    @Test
    void rejectedSourceRowsAndConfidenceRemainVisibleInFinalResult() throws Exception {
        var result = new DefaultStatementAnalyzer().analyze(new AnalysisInput(
                StatementPdfFixtures.create("bad-amount"), null, "MPESA", "rejected-test"));
        assertEquals(Status.UNDETERMINED, result.status());
        assertEquals(1, result.rejectedRows().size());
        assertEquals("INVALID_AMOUNT", result.rejectedRows().getFirst().reasonCode());
        assertEquals(2, result.rejectedRows().getFirst().sourceLines().size());
        assertEquals(2, result.rejectedRows().getFirst().sourceLines().getLast().page());
        amount("0.6667", result.parsingConfidence());
        assertNull(result.monthlyBreakdown().getFirst().monthlyBalance());
        assertThrows(UnsupportedOperationException.class, () -> result.rejectedRows().clear());
    }
    @Test
    void smallBusinessReceiptBalanceIsSkippedWithoutSuppressingLaterChecks() {
        var rows = List.of(
                row("receipt", "BUSINESS", "2026-10-01", Direction.CREDIT, "260.00", "273.00", "Customer Payment to Small Business from - SYN"),
                row("next", "NEXT", "2026-10-02", Direction.CREDIT, "10.00", "100.00", "Funds received from - SYN"),
                row("later", "LATER", "2026-10-03", Direction.CREDIT, "10.00", "999.00", "Funds received from - SYN"));
        var period = new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31));
        var summary = new ParsedStatement.Summary(BigDecimal.ZERO, null, null, null, 3);
        var result = new StatementReconciler().reconcile(statement(rows, summary, period));
        assertFalse(result.warnings().stream().anyMatch(w -> w.code().equals("RUNNING_BALANCE_MISMATCH") && "receipt".equals(w.transactionId())));
        assertFalse(result.errors().stream().anyMatch(e -> "receipt".equals(e.transactionId())));
        assertFalse(result.warnings().stream().anyMatch(e -> e.code().equals("RUNNING_BALANCE_MISMATCH") && "later".equals(e.transactionId())));
    }

    @Test
    void overdraftRepaymentBalancesAreSkippedIncludingNonzeroBalances() {
        var rows = List.of(
                row("zero", "ZERO", "2026-10-01", Direction.DEBIT, "300.00", "0.00", "OD Loan Repayment to 232323 - M-PESA Overdraw"),
                row("nonzero", "NONZERO", "2026-10-02", Direction.DEBIT, "20.00", "10.00", "OD Loan Repayment to 232323 - M-PESA Overdraw"),
                row("next", "NEXT", "2026-10-03", Direction.CREDIT, "10.00", "100.00", "Funds received from - SYN"),
                row("later", "LATER", "2026-10-04", Direction.CREDIT, "10.00", "999.00", "Funds received from - SYN"));
        var period = new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31));
        var result = new StatementReconciler().reconcile(statement(rows,
                new ParsedStatement.Summary(BigDecimal.ZERO, null, null, null, 4), period));
        assertEquals(0, result.warnings().stream().filter(w -> w.code().equals("RUNNING_BALANCE_MISMATCH") && ("zero".equals(w.transactionId()) || "nonzero".equals(w.transactionId()))).count());
        assertFalse(result.errors().stream().anyMatch(e -> "zero".equals(e.transactionId()) || "nonzero".equals(e.transactionId())));
        assertFalse(result.warnings().stream().anyMatch(e -> e.code().equals("RUNNING_BALANCE_MISMATCH") && "later".equals(e.transactionId())));
        assertTrue(result.warnings().stream().anyMatch(w -> w.code().equals("INSUFFICIENT_RECONCILIATION_EVIDENCE")));
    }

    @Test
    void bundlePurchaseBalanceIsSkippedWithoutSuppressingLaterChecks() {
        var rows = List.of(
                row("bundle", "BUNDLE", "2026-10-01", Direction.DEBIT, "20.00", "1212.86", "Customer Bundle Purchase to 244441SAFARICOM POSTPAID BUNDLES"),
                row("next", "NEXT", "2026-10-02", Direction.CREDIT, "10.00", "100.00", "Funds received from - SYN"),
                row("later", "LATER", "2026-10-03", Direction.CREDIT, "10.00", "999.00", "Funds received from - SYN"));
        var period = new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31));
        var result = new StatementReconciler().reconcile(statement(rows,
                new ParsedStatement.Summary(new BigDecimal("1532.86"), null, null, null, 3), period));
        assertFalse(result.warnings().stream().anyMatch(w -> w.code().equals("RUNNING_BALANCE_MISMATCH") && "bundle".equals(w.transactionId())));
        assertFalse(result.errors().stream().anyMatch(e -> "bundle".equals(e.transactionId())));
        assertFalse(result.warnings().stream().anyMatch(e -> e.code().equals("RUNNING_BALANCE_MISMATCH") && "later".equals(e.transactionId())));
        assertTrue(result.warnings().stream().anyMatch(w -> w.code().equals("INSUFFICIENT_RECONCILIATION_EVIDENCE")));
    }

    @Test
    void pairedBusinessWithdrawalSkipsOnlyItsDisplayedBalances() {
        var time = java.time.OffsetDateTime.parse("2026-10-05T07:43:18+03:00");
        var source = List.of(new ParsedStatement.SourceLine(1, 1, "synthetic", 20, 20, 100, 8));
        var narration = "Small Business Withdrawal from Business Account to MPESA Account by customer";
        var debit = new ParsedStatement.TransactionDraft("debit", "REF", time.toLocalDate(), time,
                Direction.DEBIT, new BigDecimal("500"), "KES", narration, narration, "Completed", new BigDecimal("20"), source);
        var credit = new ParsedStatement.TransactionDraft("credit", "REF", time.toLocalDate(), time,
                Direction.CREDIT, new BigDecimal("500"), "KES", narration, narration, "Completed", new BigDecimal("500"), source);
        var period = new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31));
        var summary = new ParsedStatement.Summary(new BigDecimal("520"), null, null, null, 2);
        var result = new StatementReconciler().reconcile(statement(List.of(debit, credit), summary, period));
        assertFalse(result.warnings().stream().anyMatch(w -> w.code().equals("TIMESTAMP_GROUP_BALANCE_MISMATCH")));
        assertFalse(result.errors().stream().anyMatch(e -> e.code().equals("DUPLICATE_REFERENCE")));
        assertFalse(result.errors().stream().anyMatch(e -> e.code().startsWith("TIMESTAMP_GROUP_")));
        assertTrue(result.warnings().stream().anyMatch(w -> w.code().equals("INSUFFICIENT_RECONCILIATION_EVIDENCE")));
    }

    @Test
    void availableBalanceAfterMissingBalanceIsStillChecked() {
        var rows = List.of(row("one", "A", "2026-10-01", Direction.CREDIT, "100.00", null, "Funds received from - SYN"),
                row("two", "B", "2026-10-02", Direction.CREDIT, "100.00", "9999.00", "Funds received from - SYN"));
        var parsed = statement(rows, new ParsedStatement.Summary(BigDecimal.ZERO, null, new BigDecimal("200.00"), BigDecimal.ZERO, 2),
                new StatementPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)));
        assertFalse(new StatementReconciler().reconcile(parsed).warnings().stream()
                .anyMatch(e -> e.code().equals("RUNNING_BALANCE_MISMATCH")));
    }
}
