# Phase 5: initial INTERNAL_MPESA scoring workflow

Phase 5 applies the **initial** combined assessment to an eligible application. Rescoring is deferred. Existing analyses submitted before this phase are not automatically advanced or failed: migration V51 marks existing rows as not enabled for automatic scoring. New INTERNAL_MPESA analysis submissions receive the flag. CLADFY decision mapping and billing rules are unchanged.

The scorecard bands in the example guide are test placeholders, not a validated lending model. Use a test tenant and a test application when checking automatic outcomes. Do not enable a scorecard for live lending based on the example values alone.

| Combined recommendation | Analysis status | Effective outcome | Application effect |
|---|---|---|---|
| APPROVE | PASSED | APPROVED | STATEMENT_VERIFIED, followed by the existing offer-readiness check |
| DECLINE | FAILED | REJECTED | STATEMENT_FAILED |
| REVIEW or incomplete components | MANUAL_REVIEW_REQUIRED | MANUAL_REVIEW_REQUIRED | STATEMENT_MANUAL_REVIEW |

APPROVE means the statement check passed, not that a loan was approved. The workflow writes a new SYSTEM review and retains the original extraction review. A human review, an application no longer in `STATEMENT_MANUAL_REVIEW`, or a newer analysis prevents an old result from being applied. The application is locked before scoring and again checked before applying the outcome; creation of another analysis and manual approval use the same application lock. The initial assessment and workflow outcome are recorded atomically and the snapshot has a unique workflow decision marker for retries.

## Manual test

1. Deploy in a test environment with Flyway enabled and check V51 applied. Existing data is retained. Set `BASE` and a bearer `TOKEN` with `APPLICATION_VARIABLE_MANAGE`, `LOAN_CREATE`, `DOCUMENT_UPLOAD`, `CREDIT_CHECK_RUN` and `CREDIT_CHECK_VIEW`. Follow `internal-mpesa-scoring-complete-api-example.md` to configure and publish a scorecard before creating each test application.
2. Use distinct test applications for the three outcomes. Configure a test-only scorecard to produce the required combination, and use statements with at least one usable complete month. For example, with component weights 60/40, statement and questionnaire scores of 100/100 give APPROVE; 0/0 give DECLINE; 50/50 give REVIEW. Use complete valid contiguous factor bands and configured question points. Create and publish a new version for each scenario; published versions cannot be edited. Use test PDFs and obtain any required password before submission.
3. Submit or upload a statement and poll:

```bash
curl --request GET \
  --url "$BASE/api/v1/applications/<APPLICATION_ID>/statement-analysis" \
  --header "Authorization: Bearer $TOKEN"
```

For the APPROVE case, an excerpt after processing is:

```json
{
  "analysis": {"provider":"INTERNAL_MPESA","status":"PASSED","recommendation":"APPROVE"},
  "review": {"decision":"APPROVED","decisionSource":"SYSTEM"},
  "effectiveOutcome":"APPROVED"
}
```

For DECLINE, expect `analysis.status: FAILED`, `analysis.recommendation: DECLINE`, `review.decision: REJECTED`, and `effectiveOutcome: REJECTED`. For REVIEW or insufficient data, expect `MANUAL_REVIEW_REQUIRED`, `REVIEW`, `MANUAL_REVIEW_REQUIRED` and `MANUAL_REVIEW_REQUIRED` respectively. Phase 6 also exposes a sanitized combined-score explanation.

4. Check the application status via `GET /api/v1/applications/<APPLICATION_ID>`. APPROVE can reach `STATEMENT_VERIFIED` or `OFFERS_READY` depending on other readiness requirements. DECLINE gives `STATEMENT_FAILED`; REVIEW gives `STATEMENT_MANUAL_REVIEW`.
5. Inspect the tenant-scoped decision and its linked assessment using a read-only LOS database session:

```sql
SELECT s.id AS snapshot_id, s.statement_analysis_id, s.scorecard_version_id,
       c.result_status, c.credit_score, c.risk_tier, c.recommendation,
       w.outcome AS workflow_outcome, w.reason AS workflow_reason, w.created_at
FROM scoring_assessment_snapshots s
JOIN scoring_combined_results c ON c.tenant_id=s.tenant_id AND c.assessment_snapshot_id=s.id
LEFT JOIN scoring_workflow_decisions w ON w.tenant_id=s.tenant_id AND w.assessment_snapshot_id=s.id
WHERE s.tenant_id='<TENANT_ID>' AND s.application_id='<APPLICATION_ID>'
  AND s.statement_analysis_id='<ANALYSIS_ID>';
```

Expect a single `APPLIED` marker. `SKIPPED` means the application changed stage, a human review existed, or a newer analysis superseded this one; `workflow_reason` identifies which. An older analysis has its enable flag false and no workflow marker. Do not change or delete these records to force a transition.

6. Verify that the initial extraction billing status and ledger are unchanged after assessment retry. Wait for the recovery interval and check that there is still one workflow marker and one scoring system decision. Scoring recovery reuses the existing extraction and does not submit or charge a new statement. **Submitting a new `/run` is a new analysis and may be billable.**

7. In controlled tests, exercise an insufficient-data statement, a workflow that has advanced, a human decision, and a newer analysis before delayed assessment completes. Confirm the calculated result cannot overwrite those cases. Simulate an assessment error or restart and check that recovery retries while the extraction and original billing record remain intact. If recovery continues failing, inspect `Unable to start internal assessment` and `Assessment snapshot recovery failed` logs.

No rescore endpoint is added. Phase 6 exposes a sanitized combined assessment through the existing statement-analysis endpoint; see `internal-mpesa-scoring-phase-6-test.md`. Detailed source evidence remains available through the read-only database checks in the Phase 3 and Phase 4 guides.
