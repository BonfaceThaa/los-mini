# Phase 3: statement factor assessment verification

Use a test tenant and a test scorecard. Publish a scorecard with the statement policy described in `internal-mpesa-scoring-complete-api-example.md` before creating the application. Use the same application's statement upload and analysis flow. Successful extraction can incur a charge; do not repeat an analysis merely to inspect this component. Existing completed initial assessments are eligible for the recovery scheduler while their applications remain in `STATEMENT_MANUAL_REVIEW`.

After processing, an administrator can inspect the result in the LOS database using a read-only tenant-scoped session:

```sql
SELECT s.statement_analysis_id, r.result_status, r.score,
       r.extractor_version, r.result_json
FROM scoring_assessment_snapshots s
JOIN scoring_statement_results r
  ON r.tenant_id = s.tenant_id AND r.assessment_snapshot_id = s.id
WHERE s.tenant_id = '<TENANT_ID>'
  AND s.application_id = '<APPLICATION_ID>'
  AND s.statement_analysis_id = '<ANALYSIS_ID>';
```

The JSON records the statement period, parser/classification/metric versions, usable and excluded months, factor measurements, points, weights, reasons and transaction evidence IDs. Its `status` is `COMPLETE` with a 0–100 component score when all enabled factors are calculable and at least one usable month is available. With the example's flat 50-point bands and certain classifications, expect `50.00`. These bands are test placeholders, not a validated credit policy.

For no usable complete months, missing monthly records, duplicate monthly records or reconciliation errors, expect `REVIEW` and a null score. A month is usable only when coverage is complete, its status is not undetermined and the statement has no reconciliation errors. Partial months are excluded. An enabled factor that cannot be measured also produces `REVIEW`. A disabled debt factor is omitted; if enabled, the supported measures are `AVERAGE_MONTHLY_AMOUNT` and `PERCENT_ELIGIBLE_INFLOWS`. A zero or missing eligible inflow makes the percentage unavailable. Counts are averages per usable month. Narration matching is case/whitespace normalized and uses prefixes `DEPOSIT OF FUNDS` and `CUSTOMER WITHDRAWAL AT`; Fuliza counts classified disbursement rows, not inferred distinct loans. Uncertain Fuliza classification or unresolved monthly eligibility affecting surplus or debt applies the configured low score when the measurement remains available. Reconciliation errors exclude the entire statement from factor scoring so duplicate references do not inflate counts.

The existing API exposes the questionnaire component and statement analysis. The statement component is combined with the questionnaire in Phase 4; Phase 5 applies eligible initial recommendations to the workflow. Phase 6 exposes the combined assessment and sanitized factor details through the endpoint. Assessment processing is idempotent for the initial snapshot and the recovery scheduler fills a missing component when eligible. No CLADFY decision behavior is changed.

## M-PESA statement patterns

Parser `mpesa-table-v5` ignores a completed `KCB M-PESA Loan Request` row only when both its paid-in and withdrawn amounts are zero. It is a non-financial event: it is not included in normalized transactions, factor counts, cash flow or rejected rows. If the statement declares a transaction count, the reconciler includes the ignored row when comparing that count. A nonzero loan request is processed normally; other ambiguous zero-value rows and non-completed rows still require review.

Reconciliation `reconciliation-v9` recognizes `Customer Bundle Purchase with Fuliza ...` as a qualifying Fuliza payment. One completed bundle debit and one completed overdraft credit can share a receipt, including when the overdraft only partially funds the purchase and when the entries appear in either order. Both rows are retained; this exception does not suppress checks for extra entries, unrecognized payments or duplicate source rows.

These changes affect new extractions only. Stored extraction results and their scoring snapshots are immutable and do not automatically change after a deployment. Review billing and the configured repeat-analysis policy before submitting a statement again. Even after these two patterns are handled, other reconciliation errors or unresolved classifications may still produce `REVIEW`.

Classifier `narration-v5` includes credit narrations beginning `Small Business Payment to Customer via API` as business receipts, subject to the existing known-lender override. This classification is a statement-policy assumption, not independent proof of income. Exact `KCB M-PESA Withdraw` and `M-Shwari Withdraw` credits, and `KCB M-PESA Deposit` and `M-Shwari Deposit` debits, are treated as excluded savings transfers. They do not affect eligible income, spending, debt payments or monthly surplus; they remain in transaction totals, reconciliation, categories and the overall transaction-count factor. Loan disbursements and loan repayments retain their existing separate rules. Unexpected directions or unrecognized variants remain unresolved.

The legacy `minimumCompleteMonths` scorecard field is retained for compatibility but ignored. Partial and undetermined months remain excluded; scoring needs at least one usable complete month. Existing stored assessments are unchanged until recalculated.

Classification tolerance uses `app.statement.reconciliation.max-issue-percent` (default 5) across all accepted transaction rows in the statement. If the percentage of unresolved rows is strictly below the threshold, complete reconciled months can be used with warnings. Unresolved credits and debits remain visible in totals and evidence but are excluded from the surplus calculation. At or above the threshold, affected months remain undetermined. The scorecard's existing uncertainty policy still applies to affected factors.

When classification tolerance applies, unresolved transactions do not trigger uncertainty points for monthly surplus; the normal surplus band is used. The calculated surplus still excludes those transactions.

Fuliza count uncertainty is limited to unresolved credits with blank narration or Fuliza/overdraft wording; other unresolved rows do not change that factor's points. Possible candidates are included in the factor evidence alongside confirmed disbursements.
