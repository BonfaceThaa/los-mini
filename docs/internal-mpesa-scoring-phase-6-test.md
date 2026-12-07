# Phase 6: combined scoring on the statement-analysis endpoint

Use the existing tenant-scoped endpoint with a bearer token that has `CREDIT_CHECK_VIEW`:

```bash
curl --request GET \
  --url "$BASE/api/v1/applications/<APPLICATION_ID>/statement-analysis" \
  --header "Authorization: Bearer $TOKEN"
```

This is a read-only request; it does not rerun extraction or create a charge. It returns the latest analysis, not an arbitrary previous run. When its INTERNAL_MPESA initial combined assessment exists, the response adds a top-level `scoringAssessment` and fills `analysis.creditScore` and `analysis.riskTier`. Existing `analysis.statement`, `monthlySummary`, `monthlyMetrics`, `categories`, `quality`, `review`, `effectiveOutcome` and `questionnaireAssessment` remain available. CLADFY's response shape is unchanged and it does not receive `scoringAssessment`.

Example excerpt (other analysis and review fields are omitted):

```json
{
  "analysis": {
    "id": "<ANALYSIS_ID>",
    "provider": "INTERNAL_MPESA",
    "status": "MANUAL_REVIEW_REQUIRED",
    "creditScore": 56,
    "riskTier": "FAIR",
    "recommendation": "REVIEW",
    "lastAnalyzedOn": "2026-11-30T09:58:00Z"
  },
  "effectiveOutcome": "MANUAL_REVIEW_REQUIRED",
  "questionnaireAssessment": {"status":"COMPLETE","score":65.33,"reasonCodes":[]},
  "scoringAssessment": {
    "status":"COMPLETE",
    "scorecardVersion":1,
    "statementScore":50.00,
    "questionnaireScore":65.33,
    "statementWeight":60,
    "questionnaireWeight":40,
    "unroundedScore":56.132,
    "creditScore":56,
    "riskTier":"FAIR",
    "recommendation":"REVIEW",
    "reasons":[],
    "calculatorVersion":"combined-score-v1",
    "assessedAt":"2026-11-30T10:00:00Z",
    "statement": {
      "status":"COMPLETE",
      "score":50.00,
      "usableMonths":["2026-06","2026-07","2026-08","2026-09","2026-10"],
      "excludedMonths":[],
      "reasons":[],
      "factors":[
        {"code":"DEPOSIT_COUNT","measurement":0.2,"points":50,"weight":1,"uncertain":false,"reasons":[]}
      ]
    }
  }
}
```

The statement factor list above is abbreviated. The response contains every enabled factor, but never the factors' source transaction IDs, questionnaire answers, raw statement rows or account details as part of `scoringAssessment`. The existing statement sections have their existing access behavior. `lastAnalyzedOn` is the internal extraction completion time; `assessedAt` is when the combined assessment was stored. They may differ.

`scoringAssessment.recommendation` is the calculated scorecard recommendation. `analysis.recommendation` and `analysis.status` are the provider/workflow fields, and `effectiveOutcome` incorporates any recorded review. These may differ for an older assessment not automatically applied or when a human decision exists; do not infer a workflow transition from the calculated recommendation alone. A calculated `APPROVE` is not a loan approval.

For missing information, an existing combined assessment can return `status: "REVIEW"`, `recommendation: "REVIEW"`, null `creditScore`, null `riskTier` and reason codes. The statement component includes its own reasons and sanitized factor details. If assessment processing has not produced a result, if no scorecard was pinned, or if the latest analysis is still processing or failed extraction, `scoringAssessment` is omitted rather than populated with a fabricated score. Poll after processing; if it remains absent, use the Phase 4 guide to check for an assessment and logs.

## Checks

1. Fetch a complete FAIR/REVIEW case and compare `creditScore`, `riskTier`, component scores and weights with the read-only Phase 4 database query.
2. Fetch APPROVE, DECLINE and insufficient-data cases. Confirm the analysis status, review and effective outcome from Phase 5; null scores and reason codes must be preserved for insufficient data.
3. Check that a human review still controls `effectiveOutcome`, even when it differs from the calculated recommendation. A legacy pre-Phase-5 assessment may also have a calculation without an automatic workflow effect.
4. Check a pending or processing-failed analysis and a CLADFY analysis. No INTERNAL_MPESA `scoringAssessment` should appear for either, and existing CLADFY fields should be unchanged.
5. Verify a different tenant cannot retrieve the application or its scoring data, and that a user without `CREDIT_CHECK_VIEW` cannot call this endpoint. The approved access policy permits any user with `CREDIT_CHECK_VIEW` to view statement scoring for applications in their own tenant; no separate application-ownership check applies to this endpoint.

The example factor bands that yield 50 points in the setup guide are placeholders, not validated lending criteria. No database migration is required for Phase 6.
