# Document Checklist Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Support deferred evidence, staff document decisions, replacement alerts and a server-enforced claim approval gate.
**Architecture:** Extend the existing attachments module with requirement snapshots and immutable review history. Reuse claim authorization, locks, versions, shared conversations and notification receipts. Angular displays backend checklist state and never decides evidence sufficiency.
**Tech Stack:** Java 21/Spring Boot, PostgreSQL/Flyway, Angular 21, Docker, existing REST and polling.
**Spec:** docs/superpowers/specs/2026-12-02-document-checklist-design.md (approved by user).

## Global Constraints

- Only assigned qualified officers review or waive evidence; claimants own their deferrals and uploads.
- Claim approval requires all required items accepted or explicitly waived with a reason; checks occur in the decision transaction.
- JPEG/PNG/PDF, 10 MiB per file; 10 current files per item including Other; 100 stored files per claim including superseded history.
- Deferred files remain outstanding. Uploading does not mean acceptance. Rejection requires a reason. Preserve replacement/review history.
- No automatic chat sends, real email, real payments, new authentication or public deployment.
- Existing claims are migrated as legacy; every new claim requires checklist fields. Templates are fictional configurable demo guidance, not verified six-market policy rules.
- Keep changes in the existing codex/claims-backend worktree. No push or merge.

## Review Focus

- Lost upload responses: same retry key and content must yield one attachment and one alert.
- Old browser forms: stale review/approval must fail after evidence changes.
- Reassignment: only the current qualified assignee can act; old assignee cannot read alerts.
- Changing policy/category: queued evidence cannot silently attach to a different requirement.
- Notification read state: document alerts must not clear unrelated conversation replies.

## Shared interfaces

Preview GET /api/v1/policies/{id}/document-checklist?incidentType=FIRE returns `{version,marketCode,claimType,incidentType,items:[{code,title,guidance,required}]}`. Incident categories MOTOR: COLLISION, THEFT, GLASS, OTHER; PROPERTY: FIRE, FLOOD, THEFT, OTHER. OTHER code always denotes optional supplementary evidence.

Create claim adds `{incidentType,checklistVersion,documentDeclarations:[{code,intent}]}` where intent is UPLOAD_NOW or UPLOAD_LATER, one for each required item. UPLOAD_NOW does not satisfy evidence; only successful uploads create files. Backend validates template version and declarations before creation. Template baseline: motor collision photos + repair quotation; glass damage photos + repair quotation; motor theft police report + ownership evidence; property fire/flood damage photos + repair quotation; property theft police report + list of missing property; OTHER incident description/evidence photos required, Other supporting documents optional. All examples are fictional and deferrable/waivable. Linked policy itself is not requested again.

Checklist GET /api/v1/claims/{id}/document-checklist returns `{id,version,legacy,canReview,canDefer,approvalBlocked,requiredCount,acceptedCount,pic,items,events}`. pic is null or `{displayName}`. Item: `{id,code,title,guidance,required,status,deferred,deferReason,waived,waiverReason,files,reviews}`. Item status: NEEDED, DEFERRED, PENDING, REJECTED, ACCEPTED, WAIVED. File adds `{requirementId,reviewStatus,reviewReason,current,replacesAttachmentId}` to existing attachment fields. reviewStatus: PENDING, ACCEPTED, REJECTED. reviews contains `{id,attachmentId,decision,reason,reviewerName,createdAt}`. events contains `{id,action,detail,createdAt,requirementId,attachmentId}`. Read routes return permitted claim data only.

PUT .../document-checklist/{item}/deferral `{deferred,reason}` and POST .../{item}/waiver `{waived,reason}` return updated checklist. POST .../attachments/{file}/review `{decision:'ACCEPT'|'REJECT',reason}` returns updated checklist. Mutations require If-Match quoted claim version; review/waiver also Idempotency-Key. Upload multipart adds requirementId, optional replacesAttachmentId, Idempotency-Key and If-Match. Returns attachment plus claimVersion. Default requirement for legacy upload may be Other; checklist-enabled upload requires explicit requirement. Every evidence mutation increments claim version under existing team/claim locks. Idempotent retry may return original response; frontend reloads latest checklist after mutations.

Notification items add requirementId/attachmentId when applicable; events DOCUMENT_REJECTED, DOCUMENT_ACCEPTED, DOCUMENT_UPLOADED, DOCUMENT_WAIVED, DOCUMENT_WAIVER_CLEARED use source ACTIVITY and existing read receipts. Documents opens and focuses relevant requirement; only displayed document event IDs are marked read. Existing MESSAGE/REQUEST_INFORMATION/RESPOND still open Conversation.

### Task 1: Backend evidence workflow and API

**Files:** New migration V6__document_checklists.sql, attachments/ChecklistService.java, ChecklistController.java, typed DTOs/template resource; modify AttachmentService/Controller, ClaimService, NotificationService/Controller and common API documentation; new DocumentChecklistIntegrationTest.java, update BackendIntegrationTest helpers and API docs/examples.
**Consumes:** Existing ClaimAccess, Data, Idempotency, audit events, attachment storage and claim transactions.
**Produces:** Shared interfaces above, database migration and approval gate.

- [x] Write and run failing integration tests for deferred submission, missing declarations, missing checklist bypass, owner-only preview, upload/review/reject/replace/accept, waiver, blocked approval, version conflict and private notifications.
- [x] Implement template loading/snapshots, migration, requirements, reviews, mutation authorization/idempotency and approval gate. Add file/event requirement associations with claim integrity.
- [x] Add failure tests for lost-response upload replay, cross-item replacement, current/history limits, stale correction, invalid content, terminal mutation, legacy migration and reassign/qualification access. Include concurrent evidence/approval case using versions/locks.
- [x] Update existing integration fixtures to declare new claims and deliberately satisfy requirements when testing unrelated approval flows, preserving meaningful existing assertions.
- [x] Run `docker compose --profile test run --rm tests mvn -B test` and `... mvn -B spotless:apply`; run tests again only if semantic fixes require it. Expected: all tests pass, migration runs, formatted code.
- [x] Document exact endpoints/examples/errors, commit backend task. Report any interface changes before frontend starts.

### Task 2: Claimant and officer UI

**Files:** New checklist.component.ts/html, checklist-model.mjs/test; modify new-claim component/templates, claim-detail component/templates, notifications component, models.ts, api.service.ts, submission.mjs/test, styles.css and package test command.
**Consumes:** Task 1 shared API interfaces.
**Produces:** Submission checklist, persistent document workspace, staff decisions/replacements, contextual chat and focused notification navigation.

- [x] Write failing helper tests for required declaration validation, deferred rows, submission intents, targeted replacement/notification routing and explicit-send contextual messages. Test preservation of upload intent metadata and retry keys across partial failures.
- [x] Implement backend preview selection with stale-response protection and confirm/reset when policy/category changes with queued data. Require upload or deferral for each mandatory row. Keep claim creation and failed upload recovery create-once.
- [x] Implement document rows with guidance, files, all states, history, reviewer feedback, per-file review forms, reason-required rejection/corrections, waiver/unwaiver, deferral and replacement uploads. Respect terminal/role capabilities from API.
- [x] Wire Ask PIC to editable conversation draft; show assigned officer or Awaiting assignment. Never send automatically. Disable approval with an explanation of unresolved required items, retaining backend authority.
- [x] Extend alerts to document events, focus requested row, and mark only displayed document alerts read. Restore role/market/screen/open tab behaviour.
- [x] Run `npm test` (expected all pass) and `npm run build` (expected production bundle); format changed files with pinned Prettier. Commit frontend task.

### Task 3: End-to-end verification and integration

**Files:** README.md, docs/ai-journal.md and minimal fixes shown necessary by verification.
**Consumes:** Backend and frontend completed tasks.
**Produces:** Running local preview, verified feature, actual limitations documented.

- [x] Rebuild/restart backend locally, retain existing database and evidence volumes. Verify health and Flyway completion.
- [x] In browser create a fictional claim with deferred requirements; refresh to see saved checklist; upload evidence; officer rejects with reason; claimant receives alert and reuploads; officer accepts; approval is blocked before completion and available after requirements accepted. Check Ask PIC draft without sending and manager read-only state.
- [x] Run final relevant automated checks and produce whole-feature review package from baseline 87d431f. Fresh reviewer checks spec, authorization/concurrency, tests and Review Focus above. Fix important findings with regressions and recheck.
- [x] Update journal/README with verification evidence and limitations. Commit; leave worktree local, no push or merge.
