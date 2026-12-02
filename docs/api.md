# Claims API contract

Base URL for Docker: `http://localhost:18080/api/v1`. Interactive documentation: `/swagger-ui/index.html`; machine-readable contract: `/v3/api-docs`. This document describes the intended implemented backend contract; verification results and outstanding limits are in the README and journal.

## Local demo account selection

Use GET /auth/csrf with a cookie jar to obtain token and headerName. POST JSON {"accountCode":"th.claimant"} to /demo/session with that CSRF header and cookies. Fetch /auth/csrf again after selection: the session and CSRF token are rotated. Preserve cookies and send the refreshed CSRF header on all writes, including uploads. Roles and access scope are resolved from the seeded server record, not request fields.

This endpoint exists only under the local profile. It is an explicit demo account selector, not production identity verification. Account codes use market prefixes hk, id, nz, kr, tw, th followed by .claimant, .other, .motor, .property, .trainee or .manager. For example, th.claimant has motor and property policies. The .other account has none and is used to test isolation. Trainees cannot own live claims. Both seeded specialists are qualified for both types, with different primary specialisms.

## Request conventions

Dates are ISO 8601 UTC instants; IDs are UUIDs. Money is a decimal string, never a floating-point number. Currency is inherited from the policy. Claimants cannot submit a payout amount. List parameters are `page` (zero based) and `size` (1–100, default 20). Sort order is deterministic per endpoint.

Claim changes require `If-Match: "<version>"`, using the latest version returned by claim detail. Creation, approval, rejection and information responses require an `Idempotency-Key` of at most 128 characters. Retry the same request with the same key after a network failure. A new action uses a new key. Different input with a previously used key returns 409. Uploads, document reviews and waivers also require an idempotency key. All evidence writes require If-Match. Append-only comments use no version header.

## Claimant journey

1. `GET /policies` lists only the authenticated claimant's linked policies.
2. `POST /claims` creates a claim with `policyId`, `incidentAt`, `location`, `description`, `incidentType`, `checklistVersion` and `documentDeclarations`. Location is at most 300 characters, description at most 5,000. Incident must be in the policy period and not in the future. A 201 response includes Location and the claim reference.
3. `POST /claims/{id}/attachments` optionally uploads one multipart `file`. File failure does not undo submission. JPEG, PNG and PDF only; at most 10 MiB per file, 10 current files per item, and 100 stored files per claim including replacement history.
4. `GET /claims/{id}` returns current status, version, allowed actions, policy snapshot, open request and public payment summary. Internal estimates, staffing and notes are excluded.
5. `GET` or `POST /claims/{id}/messages` reads or adds a shared message. POST body: `{"body":"When will the review start?"}`. Text is at most 5,000 characters.
6. `POST /claims/{id}/information-requests/{requestId}/response` submits `response` and `attachmentIds`. At least one text response or attachment is required. Attachments must already belong to this claim. This explicit action returns the claim to review; an ordinary comment does not.
7. `GET /claims/{id}/timeline` shows public business history, separate from conversation.

Example submission:

```json
{
  "policyId": "<ID returned by GET /policies>",
  "incidentType": "COLLISION",
  "checklistVersion": "demo-1",
  "documentDeclarations": [
    {"code":"DAMAGE_PHOTOS","intent":"UPLOAD_LATER"},
    {"code":"REPAIR_QUOTATION","intent":"UPLOAD_NOW"}
  ],
  "incidentAt": "2026-11-30T08:30:00Z",
  "location": "Bangkok",
  "description": "My parked vehicle was damaged. Photos will follow."
}
```

## Document checklist

Fetch `GET /policies/{id}/document-checklist?incidentType=COLLISION` for the linked policy. The response includes the template version, market, claim type, incident category and ordered items with code, title, guidance and required flag. Motor supports COLLISION, GLASS, THEFT and OTHER. Property supports FIRE, FLOOD, THEFT and OTHER. These fictional templates can vary by market. Declare exactly one UPLOAD_NOW or UPLOAD_LATER for each required code when creating the claim. An outdated template returns 409. The claim stores a snapshot of the selected rows.

`GET /claims/{id}/document-checklist` returns claim id/version, legacy, canReview, canDefer, approvalBlocked, requiredCount, acceptedCount (required items accepted or waived), pic (displayName or null), items and events. Each item includes its deferral, waiver, current and superseded files and review history. The status is WAIVED, REJECTED, PENDING, ACCEPTED, DEFERRED or NEEDED in order of precedence. All mutations below require a quoted claim version and CSRF.

| Method and route | Input and result |
| --- | --- |
| PUT /claims/{id}/document-checklist/{item}/deferral | Claimant sends `{"deferred":true,"reason":"Waiting for the garage"}` for a missing required item. Reason optional. Returns checklist. |
| POST /claims/{id}/attachments | Multipart file, requirementId, optional replacesAttachmentId. Returns created file with claimVersion. Pre-migration legacy claims can omit requirementId to use Other. |
| POST /claims/{id}/attachments/{file}/review | Assigned qualified officer sends `{"decision":"REJECT","reason":"Quotation missing the total"}` or ACCEPT. Rejection and corrections require reasons. Returns checklist. |
| POST /claims/{id}/document-checklist/{item}/waiver | Assigned qualified officer sends `{"waived":true,"reason":"Equivalent evidence reviewed"}`. Clearing also requires a reason. Returns checklist. |

Each POST above requires an Idempotency-Key. Use the same key and input to retry a lost response, then reload the checklist. Only a current rejected file from the same item can be replaced. Approval returns 409 DOCUMENTS_OUTSTANDING until every required item is accepted or waived. Terminal claims preserve read-only evidence history. Errors include 412 for stale versions, 428 for missing versions, 413 for invalid file size, 415 for unsupported signatures, 422 for invalid declarations or missing reasons, 409 for storage limits and 404 for inaccessible resources.

Document notification kinds are DOCUMENT_UPLOADED, DOCUMENT_REJECTED, DOCUMENT_ACCEPTED, DOCUMENT_WAIVED and DOCUMENT_WAIVER_CLEARED. These use source ACTIVITY, requirementId and attachmentId when applicable. Mark only displayed document event IDs as seen when opening Documents.

## Officer journey

`GET /claims?assignment=mine` returns assigned queue summaries. Optional `status`, `claimType`, and `assignment=unassigned` filters cannot widen market access. Team queue summaries do not grant detail access to another officer's claims.

| Method and route suffix | Body | Effect |
| --- | --- | --- |
| POST /claims/{id}/start-review | `{}` | Submitted to Under review |
| PUT /claims/{id}/estimate | `{"amount":"40000.00","rationale":"Preliminary repair assessment"}` | Internal estimate only; null amount clears it |
| POST /claims/{id}/information-requests | `{"question":"Please supply the repair report."}` | Under review to Information needed |
| POST /claims/{id}/approve | `{"approvedAmount":"38000.00","explanation":"Covered repair costs."}` | Approved; durable payment request created |
| POST /claims/{id}/reject | `{"reason":"Explanation based on the assessment."}` | Rejected with visible explanation |
| POST /claims/{id}/internal-notes | `{"body":"Internal assessment note"}` | Staff-only append; no lifecycle change |

All decision actions require the current assignee to be qualified. Managers are not automatically approvers. There is no manual settlement endpoint and no generic status update endpoint. Decisions are final in this prototype. Shared messages remain available after a decision; new evidence does not.

## Reply notifications

`GET /notifications?page=0&size=20` returns unread replies, newest first, using the standard page envelope. Items contain `id`, `source` (`MESSAGE` or `ACTIVITY`), `kind` (`MESSAGE`, `REQUEST_INFORMATION`, `RESPOND`), `claimId`, `reference` and `createdAt`. Only accessible claims are included: claimant ownership, officer assignment or manager market team. Own messages and internal notes are excluded. Existing unread replies are returned when selecting an account too.

`POST /notifications/{source}/{id}/read` marks one accessible reply read and returns 204. Repeating the request is harmless. `POST /notifications/seen` accepts `{"claimId":"<uuid>","source":"MESSAGE","ids":["<displayed message uuid>"]}` to mark up to 100 displayed messages or activities read for an accessible claim. It does not mark later replies that the UI has not loaded. Both require a selected-account session and CSRF. Read receipts belong to each user and persist across account selections.

The UI polls every 15 seconds while visible, shows a red unread badge and a popup for newly received replies, and clears displayed replies when their conversation is opened. Inside an open claim dialog, new replies also produce an inline notice. These are in-app notifications, not OS push or email.

## Team management and reporting routes

Managers use their own market only. Reassignment must preserve qualifications and capacity. Capacity defaults to five active review claims; approved claims no longer count toward it. Qualification cannot be removed while an officer owns active claims of that type.

| Route | Contract |
| --- | --- |
| GET /teams/me/officers | Qualifications, capacity and workload |
| POST /claims/{id}/reassign | `officerId`, `reason`; If-Match required |
| PUT /teams/me/officers/{id}/capabilities/{claimType} | `readiness` is QUALIFIED or IN_TRAINING; `reason` required |
| PATCH /teams/me/officers/{id}/capacity | Integer `capacity` from 0–100 and `reason` |
| GET /teams/me/workload | Scoped status counts; manager officer breakdown |
| GET /teams/me/exposure | Manager only; totals separated by currency and unestimated counts |
| GET /teams/me/performance | Officer/manager; optional inclusive `from` and exclusive `to`, maximum 366 days; defaults to last 30 days |

Performance counts approved and rejected decisions by decidedAt, including approvals later settled. Average duration includes customer waiting time; it is not officer working time. An empty period has a null average. Exposure uses estimates before decision and approved amounts while unpaid, never both. Settled and rejected claims contribute zero.

## Errors

Errors use problem JSON with a machine-readable `code`. 401 means select a demo account; 403 means the action or CSRF token is not permitted; 404 covers missing and inaccessible resources; 409 means a workflow or idempotency conflict; 412 means stale If-Match; 428 means missing If-Match; 413 means too large; 415 means unsupported file type; 422 means invalid request data.

Never silently retry a stale decision with a new version: refresh the claim and let the officer review the changes. Payment errors remain internal; they do not turn an approved claim into a rejected one.

## Current metadata limitations

The OpenAPI success schemas describe claimant and staff claim details separately. Two small metadata gaps remain: Swagger marks Idempotency-Key required for start-review and information-request creation although those endpoints do not require it; staff allowedActions does not yet list estimate and internal-note operations. Use the route table above for those operations until the metadata follow-up is complete.
