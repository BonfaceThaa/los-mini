package com.credvenn.lm.scoring;

import com.credvenn.stmt.analyzer.core.AnalysisResult;
import com.credvenn.stmt.analyzer.core.AnalysisResult.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.*;
import org.springframework.stereotype.Component;

/** Calculates a statement component from a persisted extraction and published policy. */
@Component
public class StatementFactorCalculator {
    public static final String VERSION = "statement-factors-v4";
    public record Factor(String code, BigDecimal measurement, BigDecimal points, BigDecimal weight,
                         boolean uncertain, List<String> evidence, List<String> reasons) {}
    public record Result(String status, BigDecimal score, String extractorVersion, StatementPeriod statementPeriod,
                         Versions analyzerVersions, List<String> usableMonths, List<String> excludedMonths,
                         List<String> reasons, List<Factor> factors) {}

    public Result calculate(AnalysisResult input, ScorecardDtos.StatementPolicy policy) {
        var usable = new ArrayList<MonthlyMetrics>();
        var excluded = new ArrayList<String>();
        var seenMonths = new HashSet<YearMonth>();
        boolean duplicateMonth = false;
        for (var month : input.monthlyBreakdown()) {
            if (!seenMonths.add(month.month())) duplicateMonth = true;
            if (month.coverageStatus() == CoverageStatus.COMPLETE && month.status() != Status.UNDETERMINED
                    && input.reconciliationErrors().isEmpty()) usable.add(month);
            else excluded.add(month.month() + ":" + month.coverageStatus() + ":" + month.status());
        }
        var reasons = new ArrayList<String>();
        if (duplicateMonth) reasons.add("DUPLICATE_MONTHLY_METRIC");
        if (input.statementPeriod() == null) reasons.add("STATEMENT_PERIOD_UNAVAILABLE");
        else {
            var first = YearMonth.from(input.statementPeriod().start());
            var last = YearMonth.from(input.statementPeriod().end());
            for (var month = first; !month.isAfter(last); month = month.plusMonths(1))
                if (!seenMonths.contains(month)) reasons.add("MISSING_MONTHLY_METRIC:" + month);
        }
        if (usable.isEmpty()) reasons.add("INSUFFICIENT_USABLE_MONTHS");
        if (!input.reconciliationErrors().isEmpty()) reasons.add("STATEMENT_NOT_RECONCILED");
        var months = new HashSet<YearMonth>();
        usable.forEach(m -> months.add(m.month()));
        var transactions = input.transactions().stream().filter(t -> months.contains(YearMonth.from(t.transactionDate()))).toList();
        // A duplicate reference is not necessarily a duplicate row (linked Fuliza records can share it).
        // Reconciliation errors exclude the statement above; never discard valid linked rows by ID alone.
        var factors = new ArrayList<Factor>();
        BigDecimal weighted = BigDecimal.ZERO, weights = BigDecimal.ZERO;
        for (var factor : policy.factors()) {
            if (!factor.enabled()) continue;
            var evidence = new ArrayList<String>();
            var factorReasons = new ArrayList<String>();
            BigDecimal value = null;
            boolean uncertain = false;
            if (!usable.isEmpty()) {
                switch (factor.code()) {
                    case "DEPOSIT_COUNT", "WITHDRAWAL_COUNT", "TRANSACTION_COUNT", "FULIZA_DISBURSEMENT_COUNT" -> {
                        long count = 0;
                        for (var t : transactions) {
                            String narration = t.normalizedNarration() == null ? "" : t.normalizedNarration().trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
                            boolean match = switch (factor.code()) {
                                case "DEPOSIT_COUNT" -> t.direction() == Direction.CREDIT && narration.startsWith("DEPOSIT OF FUNDS");
                                case "WITHDRAWAL_COUNT" -> t.direction() == Direction.DEBIT && narration.startsWith("CUSTOMER WITHDRAWAL AT");
                                case "FULIZA_DISBURSEMENT_COUNT" -> "OVERDRAFT_DISBURSEMENT".equals(t.classification().transactionType()) && "Fuliza".equalsIgnoreCase(t.classification().loanProvider());
                                default -> true;
                            };
                            if (match) { count++; evidence.add(t.id()); }
                            if ("FULIZA_DISBURSEMENT_COUNT".equals(factor.code()) && possibleUnclassifiedFuliza(t)) {
                                uncertain = true;
                                evidence.add(t.id());
                            }
                        }
                        value = BigDecimal.valueOf(count).divide(BigDecimal.valueOf(usable.size()), 8, RoundingMode.HALF_UP);
                    }
                    case "MONTHLY_SURPLUS" -> {
                        value = average(usable.stream().map(MonthlyMetrics::monthlyBalance).toList());
                        for (var m : usable) {
                            boolean tolerated = m.warnings().stream().anyMatch(w -> "CLASSIFICATION_TOLERANCE_APPLIED".equals(w.code()));
                            for (var e : m.evidence()) {
                                if (e.role() == CalculationRole.INFLOW || e.role() == CalculationRole.DEBT_PAYMENT || e.role() == CalculationRole.SPENDING) evidence.add(e.transactionId());
                                if (e.role() == CalculationRole.UNRESOLVED && !tolerated) uncertain = true;
                            }
                        }
                    }
                    case "DEBT_PAYMENTS" -> {
                        var debt = average(usable.stream().map(MonthlyMetrics::eligibleDebtPayments).toList());
                        if ("AVERAGE_MONTHLY_AMOUNT".equals(factor.measure())) value = debt;
                        else if ("PERCENT_ELIGIBLE_INFLOWS".equals(factor.measure())) {
                            var inflow = average(usable.stream().map(MonthlyMetrics::eligibleInflows).toList());
                            if (debt != null && inflow != null && inflow.signum() > 0) value = debt.multiply(BigDecimal.valueOf(100)).divide(inflow, 8, RoundingMode.HALF_UP);
                        }
                        for (var m : usable) for (var e : m.evidence()) {
                            if (e.role() == CalculationRole.DEBT_PAYMENT) evidence.add(e.transactionId());
                            if (e.role() == CalculationRole.UNRESOLVED) uncertain = true;
                        }
                    }
                    default -> factorReasons.add("UNSUPPORTED_FACTOR");
                }
            }
            BigDecimal points = null;
            if (value == null) factorReasons.add("MEASUREMENT_UNAVAILABLE");
            else if (uncertain) { points = policy.uncertainClassificationScore(); factorReasons.add("UNCERTAIN_CLASSIFICATION"); }
            else for (var band : factor.bands()) {
                if ((band.lower() == null || value.compareTo(band.lower()) >= 0) && (band.upper() == null || value.compareTo(band.upper()) < 0)) { points = band.points(); break; }
            }
            if (points == null) reasons.add("FACTOR_UNAVAILABLE:" + factor.code());
            else { weighted = weighted.add(points.multiply(factor.weight())); weights = weights.add(factor.weight()); }
            factors.add(new Factor(factor.code(), value, points, factor.weight(), uncertain, List.copyOf(evidence), List.copyOf(factorReasons)));
        }
        if (factors.isEmpty()) reasons.add("NO_ENABLED_FACTORS");
        else if (weights.signum() == 0 && reasons.isEmpty()) reasons.add("NO_SCORABLE_FACTORS");
        var score = reasons.isEmpty() ? weighted.divide(weights, 2, RoundingMode.HALF_UP) : null;
        return new Result(score == null ? "REVIEW" : "COMPLETE", score, VERSION, input.statementPeriod(), input.versions(),
                usable.stream().map(m -> m.month().toString()).toList(), List.copyOf(excluded), List.copyOf(reasons), List.copyOf(factors));
    }

    private boolean possibleUnclassifiedFuliza(NormalizedTransaction transaction) {
        if (transaction.direction() != Direction.CREDIT
                || transaction.classification().balanceEligibility() != BalanceEligibility.UNDETERMINED) return false;
        String narration = transaction.normalizedNarration();
        if (narration == null || narration.isBlank()) narration = transaction.rawNarration();
        if (narration == null || narration.isBlank()) return true;
        String normalized = narration.toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
        return normalized.matches(".*\\b(?:FULIZA|OVER[ -]?DRAFT)\\b.*");
    }

    private BigDecimal average(List<BigDecimal> values) {
        if (values.isEmpty() || values.stream().anyMatch(Objects::isNull)) return null;
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(values.size()), 8, RoundingMode.HALF_UP);
    }
}
