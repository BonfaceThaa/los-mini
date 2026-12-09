package com.credvenn.stmt.analyzer.core.analysis;

import com.credvenn.stmt.analyzer.core.AnalysisResult.*;
import com.credvenn.stmt.analyzer.core.parsing.ParsedStatement;
import java.math.*;
import java.util.*;

/** Exact-cent checks. Keeps every row; repeated references are review errors, not deletions. */
public final class StatementReconciler {
    public static final String VERSION = "reconciliation-v12";
    private final BigDecimal maxIssuePercent;
    public StatementReconciler() { this(new BigDecimal("5")); }
    public StatementReconciler(BigDecimal maxIssuePercent) {
        if (maxIssuePercent == null || maxIssuePercent.signum() < 0 || maxIssuePercent.compareTo(new BigDecimal("100")) > 0)
            throw new IllegalArgumentException("Issue threshold must be between 0 and 100 percent");
        this.maxIssuePercent = maxIssuePercent;
    }
    BigDecimal maxIssuePercent() { return maxIssuePercent; }
    /** Compatibility constructor; running-balance discrepancies are no longer checked. */
    @Deprecated
    public StatementReconciler(int maxMismatches, BigDecimal maxDiscrepancy) {
        this();
        if (maxMismatches < 0 || maxDiscrepancy == null || maxDiscrepancy.signum() < 0)
            throw new IllegalArgumentException("Reconciliation thresholds must be nonnegative");
    }
    public ReconciliationResult reconcile(ParsedStatement parsed) {
        var errors = new ArrayList<Diagnostic>();
        var warnings = new ArrayList<Diagnostic>();
        BigDecimal credits = new BigDecimal("0.00"), debits = credits;
        var references = new HashSet<String>();
        var pairedFees = pairedFees(parsed.transactions());
        var allowedOverdraftReferences = allowedOverdraftReferences(parsed.transactions());
        var businessTransferReferences = businessTransferReferences(parsed.transactions());
        var hustlerSavingsReferences = hustlerSavingsReferences(parsed.transactions());
        var airtimeSaleReferences = airtimeSaleReferences(parsed.transactions());
        var feeFacts = new HashSet<FeeFact>();
        var keys = new HashSet<String>();
        var summary = parsed.summary();
        java.time.LocalDateTime previousTime = null;
        for (var row : parsed.transactions()) {
            if (!keys.add(row.sourceRowKey())) errors.add(issue("DUPLICATE_SOURCE_ROW", row.sourceRowKey()));
            if (row.sourceTransactionId() != null) {
                if (pairedFees.contains(row.sourceRowKey())) {
                    // Reference reuse is expected for a fee, but an identical repeated fee
                    // still requires review. No rows are deleted; timestamp-based balance
                    // exceptions are applied independently below.
                    var fact = new FeeFact(row.sourceTransactionId(), row.transactionAt() == null ? null : row.transactionAt().toInstant(),
                            row.amount().stripTrailingZeros(), NarrationClassifier.normalize(row.rawNarration()),
                            row.runningBalance() == null ? null : row.runningBalance().stripTrailingZeros());
                    if (!feeFacts.add(fact)) errors.add(issue("DUPLICATE_REFERENCE", row.sourceRowKey()));
                } else if (!references.add(row.sourceTransactionId()) && !allowedOverdraftReferences.contains(row.sourceTransactionId())
                        && !businessTransferReferences.contains(row.sourceTransactionId())
                        && !hustlerSavingsReferences.contains(row.sourceTransactionId())
                        && !airtimeSaleReferences.contains(row.sourceTransactionId())) {
                    errors.add(issue("DUPLICATE_REFERENCE", row.sourceRowKey()));
                }
            }
            if (row.direction() == Direction.CREDIT) credits = credits.add(row.amount());
            else debits = debits.add(row.amount());
            var time = row.transactionAt() == null ? row.transactionDate().atStartOfDay()
                    : row.transactionAt().atZoneSameInstant(java.time.ZoneId.of("Africa/Nairobi")).toLocalDateTime();
            if (previousTime != null && time.isBefore(previousTime)) errors.add(issue("TRANSACTION_ORDER_UNRESOLVED", row.sourceRowKey()));
            previousTime = time;
        }
        warnings.add(issue("RUNNING_BALANCE_NOT_PERFORMED", null));
        compare(summary.totalCredits(), credits, "CREDIT_TOTAL_MISMATCH", errors);
        compare(summary.totalDebits(), debits, "DEBIT_TOTAL_MISMATCH", errors);
        if (summary.transactionCount() != null && summary.transactionCount() != parsed.transactions().size() + parsed.ignoredNonFinancialRows()) {
            errors.add(issue("TRANSACTION_COUNT_MISMATCH", null));
        }
        if (summary.openingBalance() != null && summary.closingBalance() != null) {
            compare(summary.closingBalance(), summary.openingBalance().add(credits).subtract(debits),
                    "CLOSING_BALANCE_MISMATCH", errors);
        }
        if (!parsed.rejectedRows().isEmpty() || !parsed.warnings().isEmpty()) errors.add(issue("PARSING_REQUIRES_REVIEW", null));
        boolean totalsAvailable = summary.totalCredits() != null && summary.totalDebits() != null;
        if (!totalsAvailable) {
            warnings.add(issue("PRINTED_TOTALS_UNAVAILABLE", null));
            warnings.add(issue("INSUFFICIENT_RECONCILIATION_EVIDENCE", null));
        } else if (errors.stream().anyMatch(e -> e.code().equals("CREDIT_TOTAL_MISMATCH") || e.code().equals("DEBIT_TOTAL_MISMATCH"))) {
            warnings.add(issue("PRINTED_TOTALS_MISMATCH", null));
        } else {
            warnings.add(issue("PRINTED_TOTALS_MATCHED", null));
        }
        int accepted = parsed.transactions().size(), rejected = parsed.rejectedRows().size();
        var rowIds = new HashSet<String>();
        for (var row : parsed.transactions()) rowIds.add(row.sourceRowKey());
        var affected = new HashSet<String>();
        boolean tolerable = !errors.isEmpty();
        for (var error : errors) {
            if (!"DUPLICATE_REFERENCE".equals(error.code()) || error.transactionId() == null
                    || !rowIds.contains(error.transactionId())) tolerable = false;
            else affected.add(error.transactionId());
        }
        if (tolerable && totalsAvailable && accepted > 0 && !affected.isEmpty()
                && BigDecimal.valueOf(affected.size()).multiply(BigDecimal.valueOf(100))
                        .compareTo(maxIssuePercent.multiply(BigDecimal.valueOf(accepted))) < 0) {
            warnings.addAll(errors);
            warnings.add(new Diagnostic("RECONCILIATION_TOLERANCE_APPLIED",
                    "Tolerated duplicate-reference errors on " + affected.size() + " distinct rows out of " + accepted
                            + "; threshold is strictly below " + maxIssuePercent.toPlainString() + " percent.", null, null));
            errors.clear();
        }
        // A descriptive accepted-row ratio, not a learned probability of correctness.
        BigDecimal confidence = accepted + rejected == 0 ? null
                : BigDecimal.valueOf(accepted).divide(BigDecimal.valueOf((long) accepted + rejected), 4, RoundingMode.HALF_UP);
        return new ReconciliationResult(errors.isEmpty() && totalsAvailable,
                credits, debits, confidence, errors, warnings);
    }
    private record FeeFact(String reference, java.time.Instant time, BigDecimal amount, String narration, BigDecimal balance) { }
    private static boolean completed(ParsedStatement.TransactionDraft row) {
        return "Completed".equalsIgnoreCase(row.transactionStatus());
    }
    private static boolean fee(ParsedStatement.TransactionDraft row) {
        if (row.direction() != Direction.DEBIT || !completed(row)) return false;
        String text = NarrationClassifier.normalize(row.rawNarration());
        return text.startsWith("CUSTOMER TRANSFER OF FUNDS CHARGE") || text.startsWith("PAY BILL CHARGE")
                || text.startsWith("PAY MERCHANT CHARGE") || text.startsWith("WITHDRAWAL CHARGE");
    }
    private static Set<String> pairedFees(List<ParsedStatement.TransactionDraft> rows) {
        var primaryReferences = new HashSet<String>();
        for (var row : rows) if (!fee(row) && completed(row) && row.sourceTransactionId() != null) {
            primaryReferences.add(row.sourceTransactionId());
        }
        var result = new HashSet<String>();
        for (var row : rows) if (fee(row) && row.sourceTransactionId() != null
                && primaryReferences.contains(row.sourceTransactionId())) {
            result.add(row.sourceRowKey());
        }
        return result;
    }
    private static Set<String> businessTransferReferences(List<ParsedStatement.TransactionDraft> rows) {
        var groups = new HashMap<String, List<ParsedStatement.TransactionDraft>>();
        for (var row : rows) if (row.sourceTransactionId() != null) {
            groups.computeIfAbsent(row.sourceTransactionId(), ignored -> new ArrayList<>()).add(row);
        }
        var result = new HashSet<String>();
        for (var entry : groups.entrySet()) {
            if (TimestampBalanceReconciler.businessAccountTransferPair(entry.getValue())) result.add(entry.getKey());
        }
        return result;
    }
    private static Set<String> airtimeSaleReferences(List<ParsedStatement.TransactionDraft> rows) {
        var groups = new HashMap<String, List<ParsedStatement.TransactionDraft>>();
        for (var row : rows) if (row.sourceTransactionId() != null)
            groups.computeIfAbsent(row.sourceTransactionId(), ignored -> new ArrayList<>()).add(row);
        var result = new HashSet<String>();
        for (var entry : groups.entrySet()) {
            var group = entry.getValue();
            if (group.size() != 2 || group.stream().anyMatch(r -> !completed(r) || r.transactionAt() == null)
                    || !group.get(0).transactionAt().toInstant().equals(group.get(1).transactionAt().toInstant())) continue;
            long sales = group.stream().filter(r -> r.direction() == Direction.DEBIT
                    && NarrationClassifier.normalize(r.rawNarration()).startsWith("SMALL BUSINESS SELL AIRTIME TO ")).count();
            long commissions = group.stream().filter(r -> r.direction() == Direction.CREDIT
                    && NarrationClassifier.normalize(r.rawNarration()).startsWith("SMALL BUSINESS SELL AIRTIME COMMISSION PAID BY ")).count();
            if (sales == 1 && commissions == 1) result.add(entry.getKey());
        }
        return result;
    }
    private static Set<String> hustlerSavingsReferences(List<ParsedStatement.TransactionDraft> rows) {
        var groups = new HashMap<String, List<ParsedStatement.TransactionDraft>>();
        for (var row : rows) if (row.sourceTransactionId() != null && !fee(row))
            groups.computeIfAbsent(row.sourceTransactionId(), ignored -> new ArrayList<>()).add(row);
        var result = new HashSet<String>();
        for (var entry : groups.entrySet()) {
            var group = entry.getValue();
            if (group.size() != 2 || group.stream().anyMatch(r -> !completed(r))
                    || !group.get(0).transactionDate().equals(group.get(1).transactionDate())) continue;
            long loans = group.stream().filter(r -> r.direction() == Direction.CREDIT
                    && NarrationClassifier.normalize(r.rawNarration()).startsWith("TERM LOAN DISBURSEMENT FOR H- FUND")).count();
            long savings = group.stream().filter(r -> r.direction() == Direction.DEBIT
                    && NarrationClassifier.normalize(r.rawNarration()).equals("SAVINGS CONTRIBUTION")).count();
            if (loans == 1 && savings == 1) result.add(entry.getKey());
        }
        return result;
    }
    /** Exactly one completed overdraft credit and one qualifying completed debit,
     * plus recognized associated fees, may share a receipt in either display order. */
    private static Set<String> allowedOverdraftReferences(List<ParsedStatement.TransactionDraft> rows) {
        var groups = new HashMap<String,List<ParsedStatement.TransactionDraft>>();
        for (var row : rows) if (row.sourceTransactionId()!=null && !fee(row)) {
            groups.computeIfAbsent(row.sourceTransactionId(),k->new ArrayList<>()).add(row);
        }
        var result = new HashSet<String>();
        for (var entry : groups.entrySet()) {
            var group = entry.getValue();
            if (group.size()!=2 || group.stream().anyMatch(r->!completed(r))) continue;
            long advances = group.stream().filter(r->r.direction()==Direction.CREDIT
                    && NarrationClassifier.normalize(r.rawNarration()).startsWith("OVERDRAFT OF CREDIT PARTY")).count();
            long payments = group.stream().filter(StatementReconciler::fulizaPayment).count();
            if (advances==1 && payments==1) result.add(entry.getKey());
        }
        return result;
    }
    private static boolean fulizaPayment(ParsedStatement.TransactionDraft row) {
        if (row.direction() != Direction.DEBIT) return false;
        String text = NarrationClassifier.normalize(row.rawNarration());
        return text.equals("AIRTIME PURCHASE WITH FULIZA")
                || text.equals("AIRTIME PURCHASE FOR OTHER WITH FULIZA")
                || text.startsWith("CUSTOMER BUNDLE PURCHASE WITH FULIZA ")
                || text.startsWith("RECHARGE FOR CUSTOMER WITH FULIZA TO ") && text.contains("SAFARICOM DATA BUNDLES")
                || text.startsWith("TERM LOAN REPAYMENT FOR H- FUND WITH OD TO ") && text.contains("HUSTLER FUND")
                || text.startsWith("MERCHANT PAYMENT FULIZA M-PESA")
                || text.startsWith("CUSTOMER SEND MONEY TO MICRO SME BUSINESS WITH FULIZA")
                || text.matches("PAY BILL(?: ONLINE)? FULIZA M-PESA(?: .*|$)")
                || text.startsWith("CUSTOMER TRANSFER FULIZA")
                || text.startsWith("CUSTOMER WITHDRAWAL AT AGENT TILL WITH FULIZA");
    }
    private static void compare(BigDecimal declared, BigDecimal observed, String code, List<Diagnostic> errors) {
        if (declared != null && declared.compareTo(observed) != 0) errors.add(issue(code, null));
    }
    static Diagnostic issue(String code, String transactionId) {
        return new Diagnostic(code, code, transactionId, null);
    }
}
