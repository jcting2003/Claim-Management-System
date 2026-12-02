# Claims API contract

Base URL for Docker: `http://localhost:18080/api/v1`. Interactive documentation: `/swagger-ui/index.html`; machine-readable contract: `/v3/api-docs`. This document describes the intended implemented backend contract; verification results and outstanding limits are in the README and journal.

## Authentication

Use `GET /auth/csrf` to establish a cookie jar and obtain `token` and `headerName`. POST form-encoded `username` and `password` to `/auth/login` with that CSRF header and cookie jar. On success, fetch `/auth/csrf` again because login rotates the session token. Preserve cookies and send the new CSRF header on all writes, including uploads and logout. No caller-supplied role or user ID is trusted.

Local-only demo password is `DemoPass123!`. Logins use market prefixes `hk`, `id`, `nz`, `kr`, `tw`, `th`, followed by `.claimant`, `.other`, `.motor`, `.property`, `.trainee`, or `.manager`. For example, `th.claimant` has motor and property policies. `.other` is an account without policies used to test isolation. Trainees cannot own live claims. Both seeded specialists are qualified for both types, with different primary specialisms.

## Request conventions

Dates are ISO 8601 UTC instants; IDs are UUIDs. Money is a decimal string, never a floating-point number. Currency is inherited from the policy. Claimants cannot submit a payout amount. List parameters are `page` (zero based) and `size` (1–100, default 20). Sort order is deterministic per endpoint.

Claim changes require `If-Match: "<version>"`, using the latest version returned by claim detail. Creation, approval, rejection and information responses require an `Idempotency-Key` of at most 128 characters. Retry the same request with the same key after a network failure. A new action uses a new key. Different input with a previously used key returns 409. Append-only comments and uploads do not require If-Match.

## Claimant journey

1. `GET /policies` lists only the authenticated claimant's linked policies.
2. `POST /claims` creates a claim with `policyId`, `incidentAt`, `location`, and `description`. Location is at most 300 characters, description at most 5,000. Incident must be in the policy period and not in the future. A 201 response includes Location and the claim reference.
3. `POST /claims/{id}/attachments` optionally uploads one multipart `file`. File failure does not undo submission. JPEG, PNG and PDF only; at most 10 MiB and 10 files per claim.
4. `GET /claims/{id}` returns current status, version, allowed actions, policy snapshot, open request and public payment summary. Internal estimates, staffing and notes are excluded.
5. `GET` or `POST /claims/{id}/messages` reads or adds a shared message. POST body: `{"body":"When will the review start?"}`. Text is at most 5,000 characters.
6. `POST /claims/{id}/information-requests/{requestId}/response` submits `response` and `attachmentIds`. At least one text response or attachment is required. Attachments must already belong to this claim. This explicit action returns the claim to review; an ordinary comment does not.
7. `GET /claims/{id}/timeline` shows public business history, separate from conversation.

Example submission:

```json
{
  "policyId": "<ID returned by GET /policies>",
  "incidentAt": "2026-11-30T08:30:00Z",
  "location": "Bangkok",
  "description": "My parked vehicle was damaged. Photos will follow."
}
```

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

`GET /notifications?page=0&size=20` returns unread replies, newest first, using the standard page envelope. Items contain `id`, `source` (`MESSAGE` or `ACTIVITY`), `kind` (`MESSAGE`, `REQUEST_INFORMATION`, `RESPOND`), `claimId`, `reference` and `createdAt`. Only accessible claims are included: claimant ownership, officer assignment or manager market team. Own messages and internal notes are excluded. Existing unread replies are returned on sign-in too.

`POST /notifications/{source}/{id}/read` marks one accessible reply read and returns 204. Repeating the request is harmless. `POST /notifications/seen` accepts `{"claimId":"<uuid>","source":"MESSAGE","ids":["<displayed message uuid>"]}` to mark up to 100 displayed messages or activities read for an accessible claim. It does not mark later replies that the UI has not loaded. Both require session authentication and CSRF. Read receipts belong to each user and persist across sign-ins.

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

Errors use problem JSON with a machine-readable `code`. 401 means sign in; 403 means the action or CSRF token is not permitted; 404 covers missing and inaccessible resources; 409 means a workflow or idempotency conflict; 412 means stale If-Match; 428 means missing If-Match; 413 means too large; 415 means unsupported file type; 422 means invalid request data.

Never silently retry a stale decision with a new version: refresh the claim and let the officer review the changes. Payment errors remain internal; they do not turn an approved claim into a rejected one.

## Current metadata limitations

The OpenAPI success schemas describe claimant and staff claim details separately. Two small metadata gaps remain: Swagger marks Idempotency-Key required for start-review and information-request creation although those endpoints do not require it; staff allowedActions does not yet list estimate and internal-note operations. Use the route table above for those operations until the metadata follow-up is complete.
