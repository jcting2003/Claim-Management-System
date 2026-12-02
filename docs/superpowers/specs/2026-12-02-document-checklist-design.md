# Claimant document checklist and staff review

Status: approved by the user on 2 December 2026, including the claim approval block until required evidence is accepted. Implementation is tracked in ../plans/2026-12-02-document-checklist.md.

Builder check: an independent reviewer found no important unanswered questions for planning on 2 December 2026.

## Purpose

Help claimants understand and supply the evidence for their claim, while giving assigned officers an accountable way to review it. Preserve the ability to report an incident before documents are ready. Keep the current Java modular backend, PostgreSQL, Angular and Docker setup.

## Agreed behaviour

- Show a document checklist with uploads associated with the relevant requirement.
- For missing documents, offer a checkbox labelled "Document not ready — I'll upload it later".
- Staff check and accept or reject submitted documents.
- Rejecting a document alerts the claimant to upload a replacement.
- Claimants can use the claim conversation to ask the PIC about uncertainty.

Interpretation: PIC means the currently assigned claims officer. If no officer is assigned, show "Awaiting assignment" and allow a message to the claims team; do not promise a named recipient or an instant response.

## Approaches

1. A basic checklist with upload links: less work, but cannot distinguish upload completion from evidence acceptance or track replacements.
2. A tracked checklist with staff review: selected in the discussion through the user's requested acceptance, rejection and re-upload flow. This adds persistent requirements, review history and notification events, and supports the intended realistic workflow.

This is a feature spanning backend, database, API and UI. Settlement calculations, draft saving, general search and payment improvements remain separate follow-up work.

## Proposed claimant journey

1. Choose a linked policy and an incident category. Motor categories initially: collision, theft, glass damage, other. Property categories: fire, flood, theft, other. The claimant's category describes the event; it does not establish coverage.
2. Fetch a checklist preview for that policy and category. Each row explains what to provide and whether it is required, conditional or optional. Reuse policy/account information already available instead of requesting redundant uploads.
3. For each applicable required row, select files or tick "Document not ready — I'll upload it later". A brief explanation is optional. Optional rows do not require that checkbox. Selecting a file clears the checkbox for that row. Changing policy/category asks before clearing queued documents or declarations.
4. Submit the incident. The existing create-once, upload-after-creation sequence stays in place. Failure to upload does not create another claim or mark evidence as supplied. Show the saved claim and any upload failures with a way to continue in its Documents tab.
5. The Documents tab retains the checklist, missing items, filenames, review feedback and actions after refresh or a later login. Allow supplementary files under "Other supporting documents".
6. "Ask about this document" opens the existing shared Conversation tab and prefills an editable reference to the requirement and, when relevant, rejected filename. The claimant sends the message explicitly; opening the conversation does not send anything.

Document guidance is configurable by market, policy product and incident category. Versioned fictional demo templates may share a baseline across markets, clearly labelled as prototype guidance rather than verified insurer requirements for all six markets. The template selection logic lives in the backend. Store a snapshot on the claim so later template changes do not silently change its obligations.

Research grounding already consulted: Chubb Thailand's property/casualty procedure describes damage photographs, repair/replacement quotations and police reports for theft/burglary. These examples guide the demo; they are not universal requirements. Source: https://www.chubb.com/th-en/claims/claim-procedure-for-p-c.html . Exact initial template rows and conditional applicability will be defined in the implementation plan as demo data.

## States and review rules

Requirement labels:

- Needed: no current evidence and no deferral.
- Will upload later: claimant explicitly deferred the missing evidence; still outstanding.
- Awaiting review: current evidence exists and at least one file has not been reviewed.
- Replacement needed: at least one current file was rejected; show its reason and targeted replacement action.
- Accepted: at least one current file exists and every current file for the requirement is accepted.
- Not required: assigned qualified officer explicitly waives the requirement, with a reason visible in the history. This is a proposed exception mechanism; claimant explanations alone do not waive requirements.

Rejecting any current file takes precedence over Awaiting review. Remaining unrejected files keep their own review states. A replacement supersedes only the rejected file being replaced, retains the original in history, and starts as Awaiting review. Adding further evidence to an accepted requirement makes it Awaiting review until the new file is checked. The claimant cannot erase rejection history or accept their own evidence. Documents uploaded on behalf of a claimant follow the same review process.

Only the assigned officer who is qualified for the claim type can accept/reject evidence or waive an item. Managers may view and reassign using current permissions; this feature does not introduce manager adjudication or trainee review authority. Acceptance means sufficient evidence for that requirement, not acceptance of policy coverage or approval of the claim.

Rejection requires a clear reason, e.g. "Please upload a quotation showing the repair items and total; this file is a payment receipt." Acceptance records reviewer and time. File decisions can be corrected while the claim is active, with a mandatory reason and a retained audit trail; correcting acceptance to rejection generates a new claimant alert. Correcting rejection to acceptance resolves its replacement requirement. Repeated identical requests must not create duplicate decisions or alerts.

Proposed approval gate: every applicable required requirement must be Accepted or explicitly Not required before the claim can be approved. Needed, deferred, rejected and unreviewed required evidence blocks approval in the backend and is explained in the UI. Optional evidence is visible but does not block approval. Rejecting a claim remains possible under existing rules when evidence is incomplete. Document completion does not automatically approve a claim.

Keep checklist status separate from the existing claim lifecycle. Rejecting a document does not reject the claim or automatically create/close a formal information request. Claim detail shows outstanding document actions alongside any open information request. Uploading files does not automatically answer an existing information request. Terminal claims keep their document history read-only.

## Persistence and API contract

Extend the attachments module with versioned checklist templates, per-claim requirement snapshots, deferral information, file-to-requirement associations, targeted replacement links and append-only review history. Use typed request/response DTOs for new endpoints. Keep query results scoped through ClaimAccess.

Proposed API surface (all beneath /api/v1):

- GET /policies/{id}/document-checklist?incidentType=...: owner-scoped preview with template version, item IDs, applicability and guidance.
- POST /claims: extend with incidentType, checklist template version and required-item declarations (UPLOAD_NOW or UPLOAD_LATER). UPLOAD_NOW is an intent, never proof of upload or acceptance. If the template changed since preview, return a conflict and show the revised requirements before creating a claim.
- GET /claims/{id}/document-checklist: current requirements, current files, feedback, history references, completion counts and permitted actions.
- PUT /claims/{id}/document-checklist/{itemId}/deferral: claimant can defer/clear a missing requirement, with an optional explanation. Cannot defer a row containing current evidence to hide its rejection or review state.
- POST /claims/{id}/attachments: extend the existing multipart upload with requirementId and optional replacesAttachmentId. Reject mismatched claim/item/file associations. Replacements must reference a rejected current file in the same requirement. Retry keys prevent duplicate persisted files after response loss.
- POST /claims/{id}/attachments/{id}/review: ACCEPT or REJECT, a reason where required, and optimistic concurrency precondition.
- POST /claims/{id}/document-checklist/{itemId}/waiver: assigned qualified officer sets or clears a waiver with a reason. A waiver satisfies that requirement independently of file reviews; clearing it recomputes status from its current evidence/deferral.

Keep the existing attachment list/download contract compatible and add metadata rather than changing existing identifiers. Authorization, CSRF, idempotency and concurrency checks apply on the server. Every evidence mutation increments the claim version under the existing lock order so a stale approval or stale file review fails instead of racing a replacement. Responses expose the updated version. Approval performs its checklist check inside the same locked transaction as the decision and payment request.

Keep JPEG/PNG/PDF signature validation and the 10 MiB file limit. Proposed storage limit adjustment: 10 current files per checklist item and 100 stored files per claim, including history, plus 10 current files in Other. This replaces the existing 10-total limit, which could otherwise prevent a rejected file being replaced. Show limits before upload; enforce them under the claim lock. Reaching the history limit gives an explicit error and an Ask PIC route; do not silently delete evidence.

Compatibility: existing active claims receive a legacy checklist containing their existing files under optional Other supporting documents; do not retroactively impose new mandatory evidence. New claims use templates and the approval gate. Existing terminal claims remain unchanged/read-only. Deploy the frontend/backend change together: after migration all newly created claims require the new checklist fields. Update API examples, tests and seed clients accordingly. A server-owned legacy marker is set only by migration for pre-existing claims; clients cannot select legacy behaviour or bypass requirements by omitting fields.

## Alerts and chat

Reuse persistent unread notifications and the current 15-second visible-page polling. A document rejection creates a shared audit event with claim, requirement, attachment and reason references in the same transaction. The claimant gets a red badge and popup for a newly observed event; the notification opens the relevant Documents row. Never show the full file or its contents in the popup.

A successful new upload/replacement produces an evidence-ready event for the assigned officer and the market manager's existing oversight scope; exclude the uploading user. Claimants may also see acceptance/waiver/correction updates. Alerts use existing per-user receipts and authorization; reading a document alert does not mark unrelated chat replies read. Opening Documents marks only the displayed document events read. Reassignment uses current scope so an old officer cannot retrieve the new claim details. Chat stays within the existing claim conversation and permissions; no email or separate direct-message service is introduced.

## Verification and acceptance

- A claimant can submit with a mix of supplied files and explicitly deferred required items; unresolved required rows without either choice are explained before submission.
- Claim creation survives partial upload failures without duplicate claims; retry keys prevent duplicate files.
- A claimant sees the same checklist, deferrals, review reasons and replacement history after refresh.
- An assigned qualified officer accepts or rejects files; rejection without a reason fails; other claimants, markets, unassigned officers, trainees and managers cannot adjudicate documents.
- Reject, alert, targeted re-upload, officer alert and acceptance work end to end with fictional files.
- The Ask PIC action opens an editable contextual message and never sends automatically.
- Approval fails on outstanding mandatory evidence, succeeds when satisfied/waived under other existing rules, and rejects stale versions or concurrent evidence changes.
- Replacement history, file limits, legacy migration and template snapshot stability are covered by integration checks.
- New APIs and error cases are documented; run relevant backend tests, frontend tests, production build and browser flows.

## Decisions left to the builder

Choose table/DTO names, indexes, reusable Angular component boundaries, compact row styling and test fixture organization. Preserve existing layout conventions and accessible labels. Do not add an insurer rule engine, OCR, AI document approval, malware-scanning claims, real email delivery or production authentication as part of this feature.
