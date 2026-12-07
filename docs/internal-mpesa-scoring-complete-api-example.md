# INTERNAL_MPESA: questionnaire, scorecard and statement analysis API example

This is a worked **test configuration**, based on the reference points and weights in the implementation plan. They are illustrative, not validated lending rules. Q3 is deliberately excluded; Q1 and Q5 have no Other option. Questions are created explicitly, not seeded by the system. These requests change application data and uploading or running a statement may incur a charge. Do not run them against production merely to inspect the payloads.

The examples assume an existing tenant with INTERNAL_MPESA selected, an active subscription, a published origination profile whose **code** is `PHONE_FINANCE`, and an authenticated user with the relevant permissions. Replace that code with your actual profile code. The tenant is obtained from the bearer token; never send a tenant ID in these requests. Use a test profile without other required questions or include any existing applicable required answers as well.

Set `BASE=http://localhost:8082` and supply `Authorization: Bearer <TOKEN>` for every request. For JSON requests also send `Content-Type: application/json`. IDs such as `<Q1_ID>` are placeholders; replace them with the corresponding `id` from the server response. These are examples, not existing IDs. Codes must be unique in the tenant; if already created, use the existing definitions or update them instead of creating duplicates. Treat the response examples below as excerpts; other fields and timestamps can appear.

## 1. Create the seven question definitions

Send each of the following seven payloads separately to:

`POST /api/v1/application-variable-definitions` — permission `APPLICATION_VARIABLE_MANAGE`.

Record each returned `id`. Duration boundaries are explicitly defined in these labels so that each answer has one choice.

### Q1: Main source of income

```json
{
  "code": "INCOME_SOURCE", "label": "What is your main source of income?",
  "sectionName": "Credit assessment", "fieldType": "SINGLE_SELECT",
  "required": true, "displayOrder": 1, "originationProfileCode": "PHONE_FINANCE", "scoringWeight": 10,
  "options": [
    {"value":"SALARY","label":"Salary / Employment","points":100},
    {"value":"BUSINESS","label":"Business / Self-employment","points":100},
    {"value":"CASUAL","label":"Casual / Contract work","points":60},
    {"value":"FARMING","label":"Farming / Agriculture","points":60}
  ]
}
```

Expected `200 OK`, for example (save `id` as `<Q1_ID>`):

```json
{
  "id":"<Q1_ID>", "code":"INCOME_SOURCE", "label":"What is your main source of income?",
  "sectionName":"Credit assessment", "fieldType":"SINGLE_SELECT", "required":true,
  "active":true, "displayOrder":1, "definitionVersion":1,
  "minimumSelections":null, "maximumSelections":null,
  "options":[
    {"value":"SALARY","label":"Salary / Employment","points":100},
    {"value":"BUSINESS","label":"Business / Self-employment","points":100},
    {"value":"CASUAL","label":"Casual / Contract work","points":60},
    {"value":"FARMING","label":"Farming / Agriculture","points":60}
  ],
  "originationProfileId":"<PROFILE_ID>", "scoringWeight":10
}
```

### Q2: Time earning from the main source

```json
{
  "code":"INCOME_DURATION", "label":"How long have you been earning income from your main source?",
  "sectionName":"Credit assessment", "fieldType":"SINGLE_SELECT", "required":true,
  "displayOrder":2, "originationProfileCode":"PHONE_FINANCE", "scoringWeight":15,
  "options":[
    {"value":"OVER_3_YEARS","label":"More than 3 years","points":100},
    {"value":"TWO_TO_THREE","label":"2 years to 3 years inclusive","points":80},
    {"value":"ONE_TO_TWO","label":"1 year to less than 2 years","points":60},
    {"value":"SIX_TO_TWELVE","label":"6 months to less than 1 year","points":40},
    {"value":"UNDER_SIX","label":"Less than 6 months","points":20}
  ]
}
```

Expected `200 OK`: a definition response like Q1, with `code: "INCOME_DURATION"`, `scoringWeight: 15`, and the supplied options. Save its `id` as `<Q2_ID>`.

### Q4: Outstanding loans

```json
{
  "code":"OUTSTANDING_LOANS", "label":"Do you currently have any outstanding loans or credit?",
  "sectionName":"Credit assessment", "fieldType":"SINGLE_SELECT", "required":true,
  "displayOrder":4, "originationProfileCode":"PHONE_FINANCE", "scoringWeight":10,
  "options":[
    {"value":"YES","label":"Yes","points":50},
    {"value":"NO","label":"No","points":100}
  ]
}
```

Expected `200 OK`: definition with `code: "OUTSTANDING_LOANS"` and `scoringWeight: 10`. Save its `id` as `<Q4_ID>`.

### Q5: Types of credit

```json
{
  "code":"CREDIT_TYPES", "label":"What types of credit do you currently have?",
  "sectionName":"Credit assessment", "fieldType":"MULTI_SELECT", "required":true,
  "displayOrder":5, "minimumSelections":1, "maximumSelections":8,
  "originationProfileCode":"PHONE_FINANCE", "scoringWeight":10,
  "options":[
    {"value":"BANK","label":"Bank loan","points":80},
    {"value":"SACCO","label":"SACCO loan","points":80},
    {"value":"MSHWARI","label":"M-Shwari / KCB M-PESA or similar mobile loan","points":60},
    {"value":"FULIZA","label":"Fuliza / overdraft","points":40},
    {"value":"DIGITAL","label":"Digital / mobile lender","points":50},
    {"value":"HIRE_PURCHASE","label":"Hire purchase / asset finance","points":70},
    {"value":"EMPLOYER","label":"Employer loan","points":80},
    {"value":"INFORMAL","label":"Informal loan","points":40}
  ]
}
```

Expected `200 OK`: definition with `code: "CREDIT_TYPES"`, `fieldType: "MULTI_SELECT"`, and `scoringWeight: 10`. Save its `id` as `<Q5_ID>`. The **lowest selected option points** are used. Its conditional applicability is configured on the scorecard below.

### Q6: Use of short-term credit for expenses

```json
{
  "code":"SHORT_TERM_CREDIT_USE", "label":"How often do you use Fuliza or other short-term credit to meet your normal expenses?",
  "sectionName":"Credit assessment", "fieldType":"SINGLE_SELECT", "required":true,
  "displayOrder":6, "originationProfileCode":"PHONE_FINANCE", "scoringWeight":20,
  "options":[
    {"value":"NEVER","label":"Never","points":100},
    {"value":"RARELY","label":"Rarely","points":80},
    {"value":"SOMETIMES","label":"Sometimes","points":50},
    {"value":"OFTEN","label":"Often","points":25},
    {"value":"VERY_OFTEN","label":"Very often","points":0}
  ]
}
```

Expected `200 OK`: definition with `code: "SHORT_TERM_CREDIT_USE"` and `scoringWeight: 20`. Save its `id` as `<Q6_ID>`. The tenant should define a consistent period for these frequency labels.

### Q7: Business operating duration

```json
{
  "code":"BUSINESS_DURATION", "label":"How long has your business been operating?",
  "sectionName":"Credit assessment", "fieldType":"SINGLE_SELECT", "required":true,
  "displayOrder":7, "originationProfileCode":"PHONE_FINANCE", "scoringWeight":5,
  "options":[
    {"value":"OVER_3_YEARS","label":"More than 3 years","points":100},
    {"value":"TWO_TO_THREE","label":"2 years to 3 years inclusive","points":80},
    {"value":"ONE_TO_TWO","label":"1 year to less than 2 years","points":60},
    {"value":"SIX_TO_TWELVE","label":"6 months to less than 1 year","points":40},
    {"value":"UNDER_SIX","label":"Less than 6 months","points":20}
  ]
}
```

Expected `200 OK`: definition with `code: "BUSINESS_DURATION"` and `scoringWeight: 5`. Save its `id` as `<Q7_ID>`.

### Q8: Time living in current area

```json
{
  "code":"RESIDENCE_DURATION", "label":"How long have you lived in your current area?",
  "sectionName":"Credit assessment", "fieldType":"SINGLE_SELECT", "required":true,
  "displayOrder":8, "originationProfileCode":"PHONE_FINANCE", "scoringWeight":5,
  "options":[
    {"value":"OVER_5_YEARS","label":"More than 5 years","points":100},
    {"value":"THREE_TO_FIVE","label":"3 years to 5 years inclusive","points":80},
    {"value":"ONE_TO_THREE","label":"1 year to less than 3 years","points":60},
    {"value":"SIX_TO_TWELVE","label":"6 months to less than 1 year","points":40},
    {"value":"UNDER_SIX","label":"Less than 6 months","points":20}
  ]
}
```

Expected `200 OK`: definition with `code: "RESIDENCE_DURATION"` and `scoringWeight: 5`. Save its `id` as `<Q8_ID>`.

## 2. Create, validate and publish the scorecard

`POST /api/v1/origination-profiles/PHONE_FINANCE/scorecards`

Use the profile **code**, not its UUID. Replace all seven definition IDs. The component weights are 60% statement and 40% questionnaire; question weights are relative within the questionnaire. Q5 is applicable only when Q4 is YES, and Q7 only when Q1 is BUSINESS. An inapplicable question is excluded even though it is required when applicable.

The statement bands below deliberately assign every value 50 points. They are **placeholders for testing the API**, not the proposed factor bands or a suitable production scoring policy. `uncertainClassificationScore: 10` is also an example. Five required factors are equally weighted; the optional debt factor is omitted in this test policy. Add it with an agreed measure and bands when testing debt scoring. Phase 5 applies calculated recommendations to eligible new applications, so use these values only with test tenants and applications.

```json
{
  "statementWeight":60,
  "questionnaireWeight":40,
  "questions":[
    {"definitionId":"<Q1_ID>","condition":null},
    {"definitionId":"<Q2_ID>","condition":null},
    {"definitionId":"<Q4_ID>","condition":null},
    {"definitionId":"<Q5_ID>","condition":{"questionCode":"OUTSTANDING_LOANS","applicableValues":["YES"]}},
    {"definitionId":"<Q6_ID>","condition":null},
    {"definitionId":"<Q7_ID>","condition":{"questionCode":"INCOME_SOURCE","applicableValues":["BUSINESS"]}},
    {"definitionId":"<Q8_ID>","condition":null}
  ],
  "statementPolicy":{
    "minimumCompleteMonths":4,
    "uncertainClassificationScore":10,
    "factors":[
      {"code":"DEPOSIT_COUNT","enabled":true,"weight":1,"bands":[{"lower":0,"upper":null,"points":50}]},
      {"code":"WITHDRAWAL_COUNT","enabled":true,"weight":1,"bands":[{"lower":0,"upper":null,"points":50}]},
      {"code":"MONTHLY_SURPLUS","enabled":true,"weight":1,"bands":[{"lower":null,"upper":null,"points":50}]},
      {"code":"TRANSACTION_COUNT","enabled":true,"weight":1,"bands":[{"lower":0,"upper":null,"points":50}]},
      {"code":"FULIZA_DISBURSEMENT_COUNT","enabled":true,"weight":1,"bands":[{"lower":0,"upper":null,"points":50}]}
    ],
    "tiers":[
      {"tier":"VERY POOR","minimum":0,"maximum":39,"recommendation":"DECLINE"},
      {"tier":"POOR","minimum":40,"maximum":54,"recommendation":"DECLINE"},
      {"tier":"FAIR","minimum":55,"maximum":69,"recommendation":"REVIEW"},
      {"tier":"GOOD","minimum":70,"maximum":84,"recommendation":"APPROVE"},
      {"tier":"EXCELLENT","minimum":85,"maximum":100,"recommendation":"APPROVE"}
    ]
  }
}
```

Expected `200 OK`: response contains `id`, `profileCode: "PHONE_FINANCE"`, `version`, `status: "DRAFT"` and the submitted `draft`. Save `id` as `<SCORECARD_ID>`.

`POST /api/v1/origination-profiles/PHONE_FINANCE/scorecards/<SCORECARD_ID>/validate` — no request body. Expected: `204 No Content`. Correct any validation error before publishing.

`POST /api/v1/origination-profiles/PHONE_FINANCE/scorecards/<SCORECARD_ID>/publish` — no request body. Expected `200 OK`, with `status: "PUBLISHED"`, `version`, `publishedAt`, and a `snapshot` containing the configuration and question definitions. Publishing makes this version available for new applications; applications created earlier retain their pinned version. It changes the active configuration, so use a test profile for this example.

Optionally fetch configured questions with `GET /api/v1/application-variable-definitions?originationProfileCode=PHONE_FINANCE`; the response contains the definitions and applicable conditions. Ensure any other required questions are also answered.

## 3. Create an application with answers

`POST /api/v1/applications`

Use a new test application **after publishing**. This sample selects both SACCO and Fuliza, so Q5 uses 40 points, the lower selected value.

```json
{
  "applicantFirstName":"Jane",
  "applicantLastName":"Doe",
  "phoneNumber":"0700000000",
  "nationalId":"12345678",
  "applicantIdType":"NATIONAL_ID",
  "dob":"1990-01-01",
  "gender":"FEMALE",
  "statementOtp":"123456",
  "requestedAmount":20000,
  "requestedTermMonths":12,
  "originationProfileCode":"PHONE_FINANCE",
  "applicationVariables":[
    {"definitionId":"<Q1_ID>","selectedValues":["BUSINESS"]},
    {"definitionId":"<Q2_ID>","selectedValues":["TWO_TO_THREE"]},
    {"definitionId":"<Q4_ID>","selectedValues":["YES"]},
    {"definitionId":"<Q5_ID>","selectedValues":["SACCO","FULIZA"]},
    {"definitionId":"<Q6_ID>","selectedValues":["SOMETIMES"]},
    {"definitionId":"<Q7_ID>","selectedValues":["TWO_TO_THREE"]},
    {"definitionId":"<Q8_ID>","selectedValues":["THREE_TO_FIVE"]}
  ]
}
```

Expected `200 OK`: response includes the application `id`, `status` initially `PENDING_KYC`, the selected profile and saved application variables. Save `id` as `<APPLICATION_ID>`. KYC proceeds asynchronously, so the application's subsequent status depends on that process and the configured workflow. DOB and gender are application data; neither is used in the current questionnaire score. Replace the example gender with the applicant's actual value.

`statementOtp` is the password supplied by the applicant for opening their M-PESA statement PDF. Replace `123456` with the actual password, as a string; the example does not generate or send an OTP to the applicant. Omit the field if there is no password or it is not yet available. For INTERNAL_MPESA the analyzer first tries to open the PDF without a password and, if it is protected, looks for a saved candidate that can open it. Supply the password before upload where possible because upload can trigger analysis automatically.

### Add a statement OTP after application creation

If the password was not available during application creation, or another candidate is needed, use `POST /api/v1/applications/<APPLICATION_ID>/statement-otps` with `LOAN_CREATE`:

```json
{"otps":["123456"]}
```

Example `200 OK` response (timestamps and IDs vary):

```json
{
  "addedCount":1,
  "retryQueued":false,
  "message":"Statement OTPs saved",
  "otps":[{
    "id":"<OTP_ID>", "otp":"123456", "status":"PENDING", "source":"MANUAL_ADD",
    "createdAt":"2026-11-29T09:00:00Z", "testedAt":null, "usedAt":null, "failureReason":null
  }]
}
```

If the application is eligible for an automatic retry, `retryQueued` can instead be `true` and the message is `Statement OTPs saved and statement analysis retry queued`. Check the analysis status before starting another run. If a protected PDF cannot be opened using any available candidate, analysis fails and another valid password is needed. The current OTP response includes the full value, so handle it as sensitive information.

If Q4 is `NO`, omit the Q5 answer; if Q1 is anything other than `BUSINESS`, omit Q7. Applicable required questions must be answered. A missing applicable required answer may cause application validation to fail; where an incomplete assessment can be evaluated, it must not be interpreted as zero.

## 4. Upload and analyze a statement

`POST /api/v1/applications/<APPLICATION_ID>/documents` — permission `DOCUMENT_UPLOAD`, multipart form data. Example:

```bash
curl -X POST "$BASE/api/v1/applications/<APPLICATION_ID>/documents" \
  -H "Authorization: Bearer $TOKEN" \
  -F "documentType=MPESA_STATEMENT" \
  -F "file=@statement.pdf;type=application/pdf"
```

Expected `200 OK`: `{ "id":"<DOCUMENT_ID>", "applicationId":"<APPLICATION_ID>", "documentType":"MPESA_STATEMENT", "originalFilename":"statement.pdf", ... }`. Save `id`. Upload may trigger analysis automatically depending on configuration and workflow; check the analysis endpoint before submitting a separate run to avoid an unintended repeat charge.

If a run is needed: `POST /api/v1/applications/<APPLICATION_ID>/statement-analysis/run?documentId=<DOCUMENT_ID>` with `CREDIT_CHECK_RUN`, no body. Expected `200 OK` with an analysis response; processing is asynchronous, so its status may still be pending or in progress. Poll the GET endpoint below. The application must be at an eligible workflow stage and the tenant must have an active subscription; the configured balance and repeat-charge policies apply. Successful transaction extraction can be billable.

## 5. Fetch the assessment

`GET /api/v1/applications/<APPLICATION_ID>/statement-analysis` — permission `CREDIT_CHECK_VIEW`.

After both components complete, for a statement component score of 50.00, an illustrative **response excerpt** is:

```json
{
  "analysis": {
    "id":"<ANALYSIS_ID>",
    "applicationId":"<APPLICATION_ID>",
    "provider":"INTERNAL_MPESA",
    "status":"MANUAL_REVIEW_REQUIRED",
    "sourceDocumentId":"<DOCUMENT_ID>",
    "creditScore":56,
    "riskTier":"FAIR",
    "recommendation":"REVIEW"
  },
  "effectiveOutcome":"MANUAL_REVIEW_REQUIRED",
  "questionnaireAssessment": {
    "status":"COMPLETE",
    "score":65.33,
    "reasonCodes":[]
  },
  "scoringAssessment": {
    "status":"COMPLETE",
    "statementScore":50.00,
    "questionnaireScore":65.33,
    "creditScore":56,
    "riskTier":"FAIR",
    "recommendation":"REVIEW"
  }
}
```

The actual response includes additional analysis and review fields, and statement summaries, monthly metrics, categories and quality where available. Values and status depend on the document, workflow and asynchronous processing; `questionnaireAssessment` can be absent until its result is ready. Poll again rather than treating its absence as a zero score.

The expected questionnaire calculation is `(10×100 + 15×80 + 10×50 + 10×40 + 20×50 + 5×80 + 5×80) / 75 = 65.33`. This is the **questionnaire component**, not the 60/40 combined credit score. Phase 4 stores a combined assessment, Phase 5 applies its recommendation to eligible new analyses, and Phase 6 exposes a sanitized scoring summary. Depending on the combined result, a new analysis may pass, fail or remain in manual review. See `internal-mpesa-scoring-phase-6-test.md`.
