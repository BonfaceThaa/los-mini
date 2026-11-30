# Phase 4: combined INTERNAL_MPESA assessment

Phase 4 calculates and persists a combined score from the two component results and the immutable scorecard captured for the initial assessment. It does not change CLADFY, billing, review records, application workflow or the statement-analysis HTTP response. In particular, `analysis.creditScore`, `analysis.riskTier` and `analysis.recommendation` do not yet show the combined assessment; workflow and API exposure are later phases. An `APPROVE` here is a calculated recommendation, not a loan approval.

## Rules

The calculation uses the persisted two-decimal statement and questionnaire component scores. It calculates `unroundedScore = statementScore × 0.60 + questionnaireScore × 0.40`, rounds that value to the nearest integer with `HALF_UP`, and selects the published scorecard's inclusive tier range. The stored JSON includes the component values, weights, unrounded and rounded scores, recommendation and calculator version. The result row references its immutable assessment snapshot; that snapshot references the scorecard version and saved answers. The corresponding component rows hold the detailed evidence and reasons.

| Rounded score | Tier | Recommendation |
|---|---|---|
| 85–100 | EXCELLENT | APPROVE |
| 70–84 | GOOD | APPROVE |
| 55–69 | FAIR | REVIEW |
| 40–54 | POOR | DECLINE |
| 0–39 | VERY POOR | DECLINE |

If either component is missing, requires review or has no valid score, the combined result is `REVIEW` with no final score or tier. Invalid persisted configuration is an operational error; it is not assigned an invented credit score. Where no published scorecard was pinned, the existing workflow remains in manual review and no combined snapshot can be created.

## Manual verification

1. Run this in a test environment. Deploy with Flyway enabled and verify migration `V50__combined_scoring_results.sql` was applied. Existing eligible initial assessments without a combined result may be populated by the recovery scheduler (default interval 60 seconds); this does not rerun extraction or create a billing charge.
2. For a new assessment, follow `internal-mpesa-scoring-complete-api-example.md`: publish the scorecard before creating the application, capture the questionnaire and run an INTERNAL_MPESA analysis. A fresh statement analysis can be billable under the tenant's repeat policy. Do not submit another analysis just to check a result.
3. Fetch the existing endpoint with `CREDIT_CHECK_VIEW` to confirm analysis completion and note its `analysis.id`:

```bash
curl --request GET \
  --url "$BASE/api/v1/applications/<APPLICATION_ID>/statement-analysis" \
  --header "Authorization: Bearer $TOKEN"
```

4. In a read-only, administrator-controlled LOS database session inspect the result:

```sql
SELECT s.id AS snapshot_id, s.scorecard_version_id, s.statement_analysis_id,
       r.result_status, r.statement_score, r.questionnaire_score,
       r.unrounded_score, r.credit_score, r.risk_tier, r.recommendation,
       r.calculator_version, r.created_at, r.result_json
FROM scoring_assessment_snapshots s
JOIN scoring_combined_results r
  ON r.tenant_id = s.tenant_id AND r.assessment_snapshot_id = s.id
WHERE s.tenant_id = '<TENANT_ID>'
  AND s.application_id = '<APPLICATION_ID>'
  AND s.statement_analysis_id = '<ANALYSIS_ID>'
  AND s.request_key = CONCAT('initial:', s.statement_analysis_id);
```

For example, if statement score is `50.00` and questionnaire score is `65.33`, expect unrounded `56.132`, `credit_score = 56`, `risk_tier = FAIR`, `recommendation = REVIEW`, and `calculator_version = combined-score-v1`. The example scorecard's statement factors assign 50 points to every band; this is only a test configuration and has not been validated for lending.

If either component is `REVIEW`, expect `result_status = REVIEW`, `credit_score`, `risk_tier` and `unrounded_score` null, and `recommendation = REVIEW`. Inspect the component results and reasons with tenant-scoped queries in the Phase 2 and Phase 3 guides. A missing row immediately after analysis may indicate processing is pending; if it persists, inspect application logs for `Unable to start internal assessment` or `Assessment snapshot recovery failed`. Scoring errors do not reverse the previously completed extraction and billing transaction.

To inspect the evidence for the same snapshot:

```sql
SELECT q.result_status AS questionnaire_status, q.result_json AS questionnaire_evidence,
       st.result_status AS statement_status, st.result_json AS statement_evidence
FROM scoring_assessment_snapshots s
LEFT JOIN scoring_questionnaire_results q ON q.tenant_id = s.tenant_id AND q.assessment_snapshot_id = s.id
LEFT JOIN scoring_statement_results st ON st.tenant_id = s.tenant_id AND st.assessment_snapshot_id = s.id
WHERE s.tenant_id = '<TENANT_ID>' AND s.id = '<SNAPSHOT_ID>';
```

The unique tenant/snapshot key makes processing idempotent. A previously stored result is retained if the recovery job revisits the assessment. Rescoring under a newer active scorecard is not implemented in this phase.
