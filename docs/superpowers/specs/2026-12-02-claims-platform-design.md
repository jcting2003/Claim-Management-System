# Claims platform design

## Purpose and priorities

Build a local claims platform that gives claimants a clear way to report incidents and communicate, gives officers an accountable review workflow, and gives managers visibility into workload and outstanding exposure. Implement the backend first. Preserve good UI and UX through clear API responses and workflow design; implement Angular screens after the backend journey works.

The agreed stack is Java with Spring Boot, PostgreSQL, Angular, REST, Kafka, and Docker. Use one modular backend. This is a design for review, not an implementation or a claim that the application already works.

The assessment targets 2–3 hours with a 5-hour cap. The complete design is broader than a guaranteed sprint deliverable. Prioritise a reliable, demonstrable backend journey over feature count. Reusability means isolating likely changes, not building a generic insurance platform.

## Agreed scope

- Six demo markets: Hong Kong SAR, Indonesia, New Zealand, South Korea, Taiwan, and Thailand.
- One claims team per market, containing motor and property specialists.
- Three roles: claimant, claims officer, and team manager. No super admin or regional manager in this version.
- Existing fictional policies are linked to claimant accounts. Claimants select their own policy; they do not enter a market or requested payout.
- Claimants report incidents, optionally attach evidence, ask questions, and respond to information requests.
- Officers have a primary specialism and independent qualifications for each claim type. Training does not confer permission to handle live claims.
- Assignment prefers qualified specialists, then qualified colleagues when specialists reach capacity. Managers can reassign within their team.
- Qualified officers approve or reject their own assigned claims without mandatory manager approval. Consultation happens outside the application.
- Officers assess payouts using evidence and policy terms. An internal estimate is optional; approval requires an amount and explanation.
- Another department handles payment. Our application requests payment and consumes confirmation. One full payment per approved claim; no instalments or partial payments.
- Claim status follows explicit business actions. General messages do not change status.

## Proposed defaults for review

These are implementation defaults proposed by the designer, rather than additional requirements supplied by the user.

| Topic | Default |
| --- | --- |
| Policy scope | Personal motor and residential property demo policies; generic fictional coverage summaries |
| Officer capacity | Five active review claims per officer, configurable per officer; demo value only |
| Active assignment workload | Assigned claims in Submitted, Under review, or Information needed; approved claims no longer consume review capacity |
| Training administration | Manager can update qualifications in their own team; log the change; no learning management workflow |
| Qualification removal | Refuse removal while the officer owns active review claims of that type; require reassignment first |
| Account setup | Seeded users and teams; no registration, policy purchase, account management, or password recovery screens |
| Authentication | Password-free local demo account selection, server session cookie, CSRF protection for writes; role and ownership checks retained |
| Attachments | JPEG, PNG, and PDF; maximum 10 MiB each and 10 per claim; local private Docker volume |
| Messages | Plain text; maximum 5,000 characters; no edit/delete in the prototype |
| Updates | REST refresh first; future UI polls an open nonterminal claim every 15 seconds and pauses when hidden |
| Currency | Policy currency is authoritative; seed HKD, IDR, NZD, KRW, TWD, and THB for the corresponding demo markets |
| Locale | English UI initially; UTC storage with explicit market time zone configuration for later display |
| Decisions | Final once approved or rejected; corrections, appeals, and reopening outside this version |

## Approaches considered

### Selected modular backend

One Spring Boot process owns claims workflow and uses a single PostgreSQL database. Domain modules expose application services and DTOs. REST supports user actions and queries. Kafka is used at the external payment boundary. This approach reduces operational work and allows related writes to share database transactions.

### Alternative separate services

Claims, assignment, and communication could run independently. This creates additional deployment, authentication, and consistency work without a demonstrated need in the assessment. The user selected the modular backend instead.

### Payment simulator boundary

A separate lightweight local simulator represents the payments department. It is a test aid, not an additional claims microservice. It consumes payment requests and publishes completion or failure events. Its persistent deduplication store is isolated from application tables; it cannot edit claims directly. No real money moves.

## Module responsibilities and reuse

| Module | Owns | Stable interface |
| --- | --- | --- |
| Identity and teams | Users, roles, teams, capabilities, capacity | Current actor and team eligibility queries |
| Policies | Policy ownership, dates, insured asset, coverage summary | Resolve a claimant's policy for an incident |
| Claims | Lifecycle, assessment, decisions, information requests, audit history | Explicit commands such as approve and request information |
| Assignment | Candidate selection and assignment rules | Assign eligible officer or explain why unassigned |
| Communication | Shared messages and private notes | Separately authorised shared and internal reads/writes |
| Attachments | Metadata, storage and authorised download | Store and retrieve evidence by opaque identifier |
| Payments | Payment request, outbox, inbox and confirmation handling | Request payment once; accept verified result |
| Reporting | Scoped read queries and aggregates | Team workload and exposure summaries |

Use package boundaries by domain, with API, application, domain, and persistence concerns separated inside larger modules. Do not force empty layers into tiny modules. Controllers validate transport inputs and call services; services enforce workflow and authorisation. Never return persistence entities directly.

Claims commands orchestrate assignment and payment request creation in the same transaction where necessary. Keep module dependencies acyclic. Reporting can use dedicated read projections across tables without gaining write ownership.

Extract small change points: an assignment policy, an attachment storage interface, and a payment messaging adapter. Keep eligibility and capacity rules configurable. Use explicit state transitions rather than a generic status setter. Avoid a generic workflow engine, universal repository abstraction, or automatic coverage calculation engine.

Spring Modulith is an optional way to verify boundaries, not a required dependency for the sprint. Its official documentation describes domain-oriented application modules: [Spring Modulith](https://spring.io/projects/spring-modulith/).

## Roles and access

| Role | Read scope | Write scope |
| --- | --- | --- |
| Claimant | Own policies and claims, public timeline, shared messages and evidence | Submit own claim, post shared message, upload evidence, answer an open information request |
| Officer | Assigned claim detail and team queue summaries | Review and assess own assigned claims for which qualified; shared messages, private notes and requests |
| Manager | Full claims and reporting for their market team | Reassign, update team qualifications and capacity, add shared messages or internal notes |

Managers do not gain claims approval authority merely by being managers. No cross-market access. No self-promotion. All resource authorisation occurs in the backend, including attachment downloads and identifiers embedded in request bodies. Return 404 for inaccessible resources to avoid disclosing their existence; use 403 for a visible resource on which the actor cannot perform an action.

Use separate claimant and staff response DTOs. Internal estimates, notes, staffing details, and payment integration errors must not appear in claimant responses. Cookies are HttpOnly and SameSite, Secure outside local HTTP development. CSRF tokens are required for state-changing browser requests. Docker networking uses localhost exposure only.

## Claim lifecycle

| Current state | Action and actor | Next state | Required conditions |
| --- | --- | --- | --- |
| None | Claimant submits | SUBMITTED | Own policy, valid incident input; ownership and policy period checked |
| SUBMITTED | System or manager assigns | SUBMITTED | Eligible officer in the same market; assignment alone does not mean review began |
| SUBMITTED | Assigned officer starts review | UNDER_REVIEW | Current capability and assignment verified |
| UNDER_REVIEW | Assigned officer requests information | INFORMATION_NEEDED | Clear claimant-visible request; one open request at a time |
| INFORMATION_NEEDED | Claimant submits a response | UNDER_REVIEW | Response explicitly references the open request; text or evidence supplied |
| UNDER_REVIEW | Assigned officer approves | APPROVED | Positive approved amount, policy currency, decision explanation |
| UNDER_REVIEW | Assigned officer rejects | REJECTED | Claimant-visible reason |
| APPROVED | Payments system confirms completion | SETTLED | Matching request, amount, currency, recipient reference and valid completion event |

The officer determines whether a response is sufficient and can request more information. Uploading a file or posting an ordinary message does not close a request. No approval while an information request is open. A decision and its audit entry are atomic.

Assignment is independent of lifecycle. Preserve the assigned officer after approval for traceability. Reassignment is permitted only for active review claims and records actor, previous owner, new owner, and reason. Terminal states cannot be changed through a generic API.

Shared questions and staff replies remain available after a decision without reopening a claim; terminal claims do not accept new evidence uploads in this version. The simulator defines payment completion as successful completion of the full payment, not merely acceptance of a payment instruction.

## Policy selection and assessment

Policy records include the holder, market, type, currency, effective dates, insured asset, and a fictional coverage summary. A policy can have multiple claims. Incident time, not today's policy status, is used for the coverage-period precheck. Model instants in UTC with an exclusive coverage end; show policy dates in the policy market's configured time zone.

For the demo, a claim outside its policy period is rejected at submission with a clear validation message. This is a simplified eligibility check, not an automatic coverage decision. Policy amendments, cancellations, joint holders, and historical endorsements are outside scope. Policies are immutable seeded records; snapshot the relevant policy details on claim creation so later integration changes do not silently alter the assessment context.

The claimant never supplies a requested payout. An invoice is evidence, not an automatically payable amount. The officer records an optional internal estimate and a final approved amount. The system validates positive amounts and currency precision but does not purport to interpret the full policy or automatically apply all sublimits and excesses.

Outstanding exposure uses the estimate for undecided claims, the approved amount for approved unpaid claims, and zero for rejected or settled claims. An undecided claim with no estimate contributes to an unestimated count, not a silently assumed zero. Do not sum currencies together or add estimate and approval for the same claim.

## Assignment and concurrency

1. Resolve the market team from the selected policy.
2. Find active officers qualified for the claim type who are below their configured capacity.
3. Prefer officers whose primary specialism matches the claim type.
4. If no specialist has capacity, consider qualified officers with another primary specialism.
5. Select the lowest active review count, then oldest last-assigned timestamp, then officer ID as deterministic tie-breakers.
6. Otherwise retain the claim unassigned, with a reason such as NO_QUALIFIED_OFFICER or TEAM_AT_CAPACITY.

A manager can reassign within the market only to a qualified active officer. For the prototype, capacity is also enforced for manual reassignment; managers may explicitly change an officer's capacity with an audit reason. The UI must show current workload before that change.

Serialise allocation per team using a locked team row during the short assignment transaction. Recalculate counts after taking the lock. All automatic assignments, manual reassignments, capacity changes, and capability changes use the same lock order: team, then claims in stable ID order. This trades per-team parallel allocation for straightforward correctness at demo scale.

On released capacity or eligibility changes, trigger a sweep of that team's unassigned claims. A periodic sweep, proposed every 30 seconds, provides recovery if a trigger is missed. Sweep oldest submissions first and apply the same lock and eligibility rules. Do not automatically move already-owned claims. A claim version protects against two simultaneous decisions or stale reassignments.

## PostgreSQL data model

Use UUID identifiers internally, a separate human-readable unique claim reference, foreign keys, UTC timestamps, and migration-controlled schemas. Store money as NUMERIC(19,2), use BigDecimal in Java, and return decimal strings in JSON. Validate fractional digits against the configured currency minor units; whole-unit currencies must not accept fractional payouts.

| Entity | Key fields and relationships |
| --- | --- |
| market | code, display_name, default_currency, time_zone |
| team | id, unique market_code, name; also the assignment lock row |
| app_user | id, role, display_name, account_code, active; staff team_id |
| officer_profile | user_id, primary_specialism, capacity, last_assigned_at |
| officer_capability | officer_id, claim_type, readiness; unique officer and type; QUALIFIED or IN_TRAINING |
| policy | id, policy_number, claimant_id, market_code, type, currency, coverage_start, coverage_end, insured_asset, coverage_summary |
| claim | id, reference, policy_id, claimant_id, market_code, team_id, type, status, assignee_id, incident_at, location, description, policy_snapshot, estimated_amount, approved_amount, decision_reason, decided_by, decided_at, created_at, updated_at, version |
| information_request | id, claim_id, question, requested_by, requested_at, response_text, responded_at; at most one open per claim |
| message | id, claim_id, author_id, visibility, body, created_at; SHARED or INTERNAL |
| attachment | id, claim_id, optional request_id, uploader_id, storage_key, original_name, media_type, bytes, created_at |
| audit_event | id, claim_id or team target, actor_id or system actor, action, timestamp, structured change details, visibility |
| payment_request | id, unique claim_id, recipient_ref, amount, currency, status, payment_reference, completed_at, last_error |
| outbox_event | event_id, aggregate_id, event_type, schema_version, payload, occurred_at, published_at, retry_count |
| processed_event | consumer_name, event_id, processed_at; unique consumer and event |
| idempotency_record | actor_id, operation, key, request_hash, resource_id, response_status, created_at; unique actor, operation and key |

Use relational columns for fields used in workflow, authorisation, filtering, and aggregation. JSONB is appropriate for policy snapshots and event payloads, not for hiding the entire domain model. Attachments are stored outside PostgreSQL; only metadata belongs in the database.

Initial indexes: claims by claimant and creation date; team, status and creation date; assignee and status; messages by claim and creation time; open information requests; unpublished outbox events. Add indexes only against actual query shapes and verify with query plans. PostgreSQL documents how column ordering affects multicolumn indexes: [PostgreSQL multicolumn indexes](https://www.postgresql.org/docs/current/indexes-multicolumn.html).

## REST contract

All application routes use `/api/v1`. Publish an OpenAPI contract with operation IDs, request/response schemas, examples, authentication, authorisation rules, validation limits, state preconditions, and error codes. The backend owns the contract; Angular consumes matching typed DTOs. Keep the contract checked against controller behaviour. OpenAPI provides a language-independent API description: [OpenAPI specification](https://spec.openapis.org/oas/latest.html).

### Conventions

- UUIDs are strings, timestamps ISO 8601 UTC, money decimal strings with explicit currency.
- Lists use zero-based page and size, default size 20, maximum 100; whitelist sort fields and include an ID tie-breaker. Responses contain items, page, size, totalElements, and totalPages.
- Claim detail and mutation responses contain version and allowedActions. These help the UI but never replace server-side checks.
- Updates to a claim require an If-Match header using its current version. Missing headers return 428; stale versions return 412. Comments and uploads are append operations and do not require the lifecycle version.
- POST claim creation, decision, and information-response commands require Idempotency-Key. Repeating the same actor, operation, key and payload returns the original result; a different payload returns 409. Keep records for the demo lifetime.
- Use 201 with Location for creation, 200 for successful commands returning updated state, and 204 for commands with no response body. Return 400 for malformed inputs, 401 unauthenticated, 403 forbidden actions, 404 absent/inaccessible resources, 409 business state conflict, 413 excessive upload, 415 unsupported type, and 422 field/business validation.
- Errors use application/problem+json with type, title, status, detail, instance, code, fieldErrors, and traceId. Do not expose stack traces.

### Endpoints

| Method and route | Actor | Purpose and important input |
| --- | --- | --- |
| GET /auth/csrf | Public local client | Obtain a CSRF token for account selection and later writes |
| POST /demo/session | Local demo client | Select accountCode; replaces the session; refresh the CSRF token afterwards |
| GET /me | User | Role, display name, and staff team context |
| GET /policies | Claimant | Own policies only |
| GET /policies/{id} | Claimant | Own policy and insured asset summary |
| POST /claims | Claimant | policyId, incidentAt, location, description; no amount, market or assignee input |
| GET /claims | All authenticated | Scoped list; staff filters include status, claimType and assignment; claimant filters cannot widen scope |
| GET /claims/{id} | Authorised actor | Role-specific detail, version, allowedActions, next action summary |
| GET /claims/{id}/timeline | Authorised actor | Paginated visible business history; excludes internal events for claimants |
| POST /claims/{id}/start-review | Assigned officer | Explicitly begin review |
| PUT /claims/{id}/estimate | Assigned officer | amount or null to clear, internal rationale; allowed in review or information-needed states |
| POST /claims/{id}/information-requests | Assigned officer | question; creates one open request and changes status |
| POST /claims/{id}/information-requests/{requestId}/response | Owning claimant | response text and existing attachment IDs; closes that request and resumes review |
| POST /claims/{id}/approve | Assigned officer | approvedAmount and claimant-visible explanation; creates payment request atomically |
| POST /claims/{id}/reject | Assigned officer | claimant-visible reason |
| GET and POST /claims/{id}/messages | Authorised actor | Shared thread only; POST accepts body |
| GET and POST /claims/{id}/internal-notes | Assigned officer or team manager | Private notes; separate route prevents client-supplied visibility escalation |
| POST /claims/{id}/attachments | Owner or assigned officer or team manager | Multipart file; shared evidence only; uploads allowed before a decision |
| GET /claims/{id}/attachments | Authorised actor | Paginated authorised attachment metadata |
| GET /claims/{id}/attachments/{attachmentId}/content | Authorised actor | Authorised download, never a public storage URL |
| POST /claims/{id}/reassign | Team manager | officerId and reason; validates market, capability, capacity and claim version |
| GET /teams/me/officers | Team manager | Qualifications, capacity, current workload |
| PUT /teams/me/officers/{id}/capabilities/{claimType} | Team manager | readiness and reason |
| PATCH /teams/me/officers/{id}/capacity | Team manager | capacity and reason |
| GET /teams/me/workload | Officer or manager | Team queue counts; manager additionally receives officer breakdown |
| GET /teams/me/performance | Officer or manager | Team decision counts and average submission-to-decision duration for a selected period |
| GET /teams/me/exposure | Team manager | Estimated and approved unpaid amounts by currency, unestimated count |

Policy detail for assigned staff is included in the authorised claim response, not granted through the claimant policy listing. The API has no user-facing settle endpoint: settlement is driven by the payment consumer. Demo selection and CSRF handling must be documented with actual executable examples when implemented.

Performance reporting accepts `from` inclusive and `to` exclusive UTC instants, defaulting to the previous 30 days and capped at 366 days. Return approvedCount, rejectedCount, decidedCount, and averageDecisionDurationHours for claims whose decided_at falls within the period. Duration is submission to decision, including time waiting for information; it is not officer working time. Count an approved claim even if it has since settled. Return a null average when no decisions exist. The first version reports team aggregates only, with no staff ranking or service-level target. This is a proposed minimal interpretation of the brief's performance requirement.

### Example submission

```http
POST /api/v1/claims
Content-Type: application/json
Idempotency-Key: 27c23c43-9384-41f1-98fd-dd37542269d8
X-XSRF-TOKEN: <session token>
Cookie: <authenticated session>
```

```json
{
  "policyId": "a8f2a20f-9e38-4bb5-85c0-fc6eab1b228d",
  "incidentAt": "2026-11-30T08:30:00Z",
  "location": "Bangkok",
  "description": "My parked vehicle was damaged. Photos will follow."
}
```

```json
{
  "id": "b6f0401b-35d5-4fca-8f91-e6347c54ac57",
  "reference": "CLM-2026-000001",
  "status": "SUBMITTED",
  "statusLabel": "Submitted",
  "nextAction": {"actor": "STAFF", "message": "Your claim is awaiting review."},
  "version": 0,
  "allowedActions": ["ADD_MESSAGE", "UPLOAD_EVIDENCE"]
}
```

Assignment metadata is available to staff, not required in this claimant response. File upload follows claim creation; an upload failure does not lose the submitted claim. The UI should retry files without resubmitting the incident.

### Example approval

```http
POST /api/v1/claims/b6f0401b-35d5-4fca-8f91-e6347c54ac57/approve
If-Match: "3"
Idempotency-Key: 50a551c5-a621-485a-8312-d38d3d0700d9
Content-Type: application/json
```

```json
{
  "approvedAmount": "38000.00",
  "explanation": "Approved repair costs following review of the evidence and policy terms."
}
```

Currency comes from the policy, not the caller. The response includes status APPROVED, the updated version, approvedAmount, currency, and a payment summary. Public wording is Approved — awaiting payment even if Kafka publishing is temporarily delayed.

```json
{
  "type": "urn:claims:problem:invalid-transition",
  "title": "Claim cannot be approved",
  "status": 409,
  "detail": "An information request is still awaiting a response.",
  "instance": "/api/v1/claims/b6f0401b-35d5-4fca-8f91-e6347c54ac57/approve",
  "code": "OPEN_INFORMATION_REQUEST",
  "fieldErrors": [],
  "traceId": "example-trace-id"
}
```

## Payment event contract and reliability

REST is for bounded user requests with immediate validation. Kafka handles the delayed payment boundary. Use topics `payments.requested.v1`, `payments.completed.v1`, and `payments.failed.v1`, keyed by paymentRequestId. Schemas and sample messages live alongside the API documentation.

The request envelope contains eventId, eventType, schemaVersion, occurredAt, correlationId, and payload. Payload contains paymentRequestId, claimId, amount, currency, and recipientRef. The recipient reference points to a fictional beneficiary already known to the simulator; bank details and identity documents are not put on Kafka. No separate human report document is needed: the structured payment request is the handoff record.

A completion carries its own eventId plus the same request, claim, amount, currency, and recipientRef, with paymentReference and completedAt. A failure carries the same request identity plus failureCode and occurredAt. No failure changes the claim to REJECTED. Payment failure remains visible to staff while the claim stays APPROVED.

Approve within one PostgreSQL transaction: validate authority/version, save decision, create the unique payment request, append history, and insert the outbox event. Return without waiting for Kafka. A background publisher retries unpublished events and marks them published only after broker acknowledgement. A crash after publishing may duplicate delivery; do not promise exactly-once transport.

The simulator deduplicates by paymentRequestId using persistent storage, including restarts. The claims consumer stores processed event IDs and changes payment/claim state in one transaction, then acknowledges the broker message. Verify request identity, exact amount/currency, recipient, and current state before applying a result. A different event ID for an already completed request must not settle twice. Duplicate identical confirmations are harmless; conflicting confirmations require investigation.

Use bounded retries for transient errors and a dead-letter topic for invalid or repeatedly failing events. Invalid amounts or unknown requests never settle a claim. Preserve correlation identifiers for diagnosis. Completion takes precedence over an earlier failure; a late failure cannot reverse settlement. This rule matters because separate result topics do not provide a single global ordering.

For the prototype, failed requests are resolved in the simulator and a completion can be emitted for the same request. Do not automatically issue a new payment request. Staff can view the failure and contact the payments department outside the app. Full reconciliation, cancellation, refunds, and operational retry screens are deferred.

## Backend support for UI and UX

The frontend follows after the backend. Design it around four small experiences: own policies, a short incident form, claim detail with next action and shared messages, and a staff workbench with queue filters and decision actions. Managers use the staff workbench with workload and reassignment controls.

The claimant should never choose the market, calculate a payout, or interpret internal statuses. Use plain labels such as Information needed and Approved — awaiting payment. Show what happened, what happens next, and whether the claimant needs to act. Preserve form input after validation errors. Confirm successful submission with a reference number.

Shared messages and internal notes must have visibly separate controls. Displaying staff-only notes in a customer thread is a failure, even if the rest of the application works. Approval and rejection require an explicit confirmation with the amount or reason. Disable repeat submits while pending, but rely on backend idempotency for correctness.

Use consistent form controls, keyboard focus, labels, inline error text, and statuses understandable without colour. Support narrow screens. Avoid attachments and entire conversations in list responses. The Angular accessibility guidance is a useful implementation reference: [Angular accessibility](https://angular.dev/best-practices/a11y).

## Performance and operational behaviour

- Page all growing lists; load claim detail, timeline, messages and evidence separately.
- Use read projections for work queues and aggregates; avoid repeated per-row policy/officer queries and unbounded ORM relationships.
- Use filtered database aggregation for workload and exposure. Do not introduce Redis or cache user-specific data before measuring a need.
- Keep assignment locks short and never wait for Kafka or file I/O while holding them.
- Limit upload size, stream file data, validate content type/signature, generate storage keys, and reject path traversal. Serve evidence as authorised downloads with safe filenames and no inline execution. Malware scanning is a future production requirement, not an implemented feature.
- Write files to temporary storage, save metadata only after successful storage, and clean up failed/orphaned uploads. Only attachment IDs belonging to the same claim can be included in a response.
- Bound worker batches and retry backoff. Report database health, broker connectivity, unpublished outbox count and oldest pending event age; a Kafka outage must not lose an approved claim.
- Use connection pooling and structured logs with correlation IDs; never log passwords, session cookies or document contents.

Proposed local performance target, to be measured rather than claimed: with 10,000 seeded claims and 10 concurrent users, p95 scoped list/detail reads below 500 ms and ordinary commands below 1 second, excluding file transfer. Record hardware, warm-up, run duration, and query plans before interpreting results. Tune only after correctness checks pass.

## Docker and local development

Use Docker Compose with PostgreSQL, a single-node development Kafka broker, the backend, and an optional payment simulator profile. Add the Angular build and same-origin reverse proxy after backend validation. Keep the simulator in the same repository but outside the claims application's module tree. It may use a separate schema and database user in the local PostgreSQL container for its own durable deduplication state.

Default full-demo startup should be a documented Compose command. Provide a faster development option that runs PostgreSQL and Kafka in Docker while Spring Boot runs from the IDE. Use named volumes for database data and evidence, health checks, environment-based configuration, migrations, and deterministic seed data. Never reset persistent volumes on normal startup.

Pin compatible runtime and image versions during implementation; do not use floating latest tags. The exact supported Java, Spring Boot, PostgreSQL, Kafka, Angular, and library versions remain a builder choice to verify before installing. Public hosting is outside scope and prohibited by the assessment. Use fictional data and neutral branding.

Compose supports defining and managing a multi-container application: [Docker Compose](https://docs.docker.com/compose/intro/features-uses/).

## Backend first delivery order

1. Establish the project, PostgreSQL migrations, seed users/policies/teams, authentication, error contract and API documentation.
2. Deliver claim creation, scoped reads, capability-based assignment, review, estimates, information requests, decisions and audit history.
3. Prove approval-to-payment-to-settlement through Kafka, including outbox/inbox and duplicate protection.
4. Add shared messages, private notes, attachments, reassignment, qualification/capacity management and basic reporting.
5. Add the thin Angular journey only after the backend flow and access checks pass.

These are dependency priorities, not a guarantee that every step fits the cap. Within 2–3 hours, aim to demonstrate the coherent backend journey using documented API calls. Use remaining time up to the cap for incomplete supporting capabilities and then frontend. At the cap, record precise omissions and working paths rather than presenting stubs as complete features.

Maintain meaningful commits, a local startup README, API/event examples, and an AI working journal recording prompts, accepted suggestions, challenges, and overrides as implementation progresses.

## Verification and acceptance

| Area | Evidence required |
| --- | --- |
| Submission | Claim created against own policy; policy values determine routing; retry does not duplicate it |
| Access | Other claimant, other market, and attachment ID manipulation denied; private notes and estimates absent from claimant responses |
| Assignment | Qualified specialists preferred; overflow goes only to qualified backup; concurrency respects capacity; queued claims assigned when capacity returns |
| Lifecycle | Invalid transitions refused; assignment alone does not start review; comments do not satisfy information requests; stale writes refused |
| Assessment | No claimant payout input; only assigned qualified officer decides; amount precision/currency validated; approval/rejection audited |
| Payments | Broker outage retains outbox event; duplicate requests do not duplicate payment; duplicate/out-of-order results do not corrupt settlement |
| Reporting | Exposure does not double-count estimates and approvals; unestimated claims counted; settled/rejected excluded from exposure; currencies separated; performance uses decision dates, includes subsequently settled approvals, and handles empty periods |
| Files | Type/size/ownership limits enforced; failed upload does not erase submitted claim |
| Startup | Fresh documented Docker startup applies migrations and seed data; restart preserves claims and evidence |
| API | OpenAPI examples match actual responses; repeatable API walkthrough completes the journey without Angular |

Use targeted domain tests for lifecycle/assignment and PostgreSQL integration tests for transactions, permissions and concurrency. Test the Kafka path with the actual local broker and simulator, including restart/duplicate cases. Add frontend checks only once a frontend exists. Record measured performance separately from functional correctness.

## Scope boundaries and references

Not included: real payments, partial settlement, appeals/reopening, policy sales, underwriting automation, production identity integration, email ingestion/delivery, live chat, translation, cross-market administration, foreign exchange aggregation, sophisticated effort scoring, or a generic workflow engine.

The user's supplied assessment is the functional source: [Young Grad Programme THA November 2026](<C:/Users/User/Downloads/Young Grad Programme THA (Nov 2026).docx>). The selected market list is a demo assumption. The linked acquisition announcement concerns accident, health and life businesses and does not establish this assessment's motor/property footprint: [Chubb acquisition announcement](https://news.chubb.com/2022-07-01-Chubb-Completes-Acquisition-of-Cignas-Personal-Accident,-Supplemental-Health-and-Life-Insurance-Business-in-Asia-Pacific).

Public examples inform generic domain understanding only: [Thailand motor insurance](https://www.chubb.com/th-en/personal/motor-insurance-type-1.html) distinguishes vehicle damage and liability coverage; [Hong Kong home insurance](https://www.chubb.com/hk-en/personal/home-insurance.html) distinguishes contents, buildings and liability. Use original fictional policy records and explanations rather than copying product wording, branding, or proprietary materials into the application.

## Review decision

Confirmed by the user: modular Java backend, PostgreSQL, Docker, backend-first delivery, clear reusable code and APIs, and the business workflow above. Proposed defaults remain reviewable, especially officer capacity, local authentication, upload limits, immutable decisions, and the precise delivery cutline. Implementation begins after design approval and a separate implementation plan.
