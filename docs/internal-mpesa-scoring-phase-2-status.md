# Questionnaire scoring: phase 2 implementation status

The pure `QuestionnaireScoreCalculator` accepts immutable question and answer snapshots supplied by its caller. It calculates normalized scores, selects the lowest points for multiple selections, evaluates configured conditions, excludes unanswered optional and inapplicable questions, and returns `REVIEW` for missing required, invalid or version-mismatched answers. It does not create questions or scores by default.

The initial assessment calculates and stores a questionnaire component result from the immutable scorecard and answer snapshots after successful INTERNAL_MPESA extraction. A scheduled recovery scan retries missing initial questionnaire results. `GET /api/v1/applications/{applicationId}/statement-analysis` returns the optional top-level `questionnaireAssessment` summary for INTERNAL_MPESA. The result is not combined with statement factors or used in a recommendation. Rescoring is not implemented. Statement decisions and billing remain unchanged. Existing configuration requests are documented in `internal-mpesa-scoring-phase-1-question-setup.md`.

An administrator may inspect the result using a read-only tenant-scoped database session:

```sql
SELECT r.result_status, r.score, r.calculator_version, r.result_json
FROM scoring_questionnaire_results r
JOIN scoring_assessment_snapshots s ON s.tenant_id = r.tenant_id AND s.id = r.assessment_snapshot_id
WHERE s.tenant_id = :tenant_id AND s.statement_analysis_id = :analysis_id;
```

`COMPLETE` contains the questionnaire component score; `REVIEW` has a null score with reasons in `result_json`. The questionnaire score is not the final credit score or a lending decision. Avoid exposing detailed answers to unauthorized users.

The calculator accepts a condition referencing one unconditional parent question and the parent option codes that make the child applicable. Configure Q5 against Q4 and Q7 against Q1 when publishing the scorecard. Application creation enforces required questions only when their scorecard condition is met. The calculator itself is deliberately pure and is not an authorization boundary. Until version reconciliation is designed, an answer whose definition version differs from the scorecard version yields `REVIEW`.

For active questionnaires, the listing overlays the active published scorecard's selected question versions and exposes `applicabilityCondition` for configured conditional questions. At application creation, selected answers are validated against the same pinned scorecard snapshot. Unscored questions continue to use their current definitions. Existing applications retain their answer and scorecard snapshots. A client that loads a questionnaire just before a newer scorecard is published should reload and retry if its submission no longer matches the active version.

## Manual API check

After configuring and publishing a scorecard, create an application with its questionnaire answers and run an INTERNAL_MPESA statement analysis using the existing application and statement endpoints. Retrieve the result with a user holding `CREDIT_CHECK_VIEW`:

```sh
curl -i "$BASE_URL/api/v1/applications/$APPLICATION_ID/statement-analysis" \
  -H "Authorization: Bearer $TOKEN"
```

Once processing finishes, an example response excerpt is:

```json
{
  "effectiveOutcome": "MANUAL_REVIEW_REQUIRED",
  "questionnaireAssessment": {
    "status": "COMPLETE",
    "score": 70.67,
    "reasonCodes": []
  }
}
```

The score is an illustrative component score, not `creditScore` or a final recommendation. If required applicable data is missing or incompatible, `status` is `REVIEW`, `score` is null and `reasonCodes` explains why. The field is absent while processing is pending, if no usable scorecard was pinned, or for CLADFY. It includes no selected answers or factor points.

Run `QuestionnaireScoreCalculatorTest` to verify scoring, conditional exclusions, lowest selected points, optional and required answers, invalid values and version mismatch. The displayed component score is rounded to two decimal places; the future combined scoring implementation must preserve adequate intermediate precision and define its own final rounding.
