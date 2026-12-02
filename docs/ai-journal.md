# AI working journal

## Design discussion

The user directed the design toward easy submission, shared comments, automatic assignment with manager override, one team per market, capability-based overflow, company-assessed payouts, and an external payments department. The user chose Java, a modular backend, PostgreSQL and Docker, then explicitly prioritised backend delivery before UI.

Accepted: domain modules and explicit state transitions; Kafka at the payment boundary; seeded fictional policies attached to claimants. Challenged: claimant-entered requested payout (removed); mandatory manager approval (removed); claims staff recording payment manually (replaced by external confirmation). Deferred: super admin, real payments, live chat and frontend implementation.

## Implementation approach

The user asked to begin after receiving the design. Work is isolated on codex/claims-backend. Java and Maven are absent on the host, so builds use the official Maven Java 21 container. Docker Desktop temporarily restarted during setup; no project code change was needed.

Use explicit JDBC SQL for visible query behaviour and transactional boundaries. Avoid a generic workflow engine or automatic policy interpretation. Keep domain validation separately testable and HTTP access rules independently verified.

Initial rule tests failed because the rule classes did not yet exist. Dependency resolution succeeded. First compilation exposed an HttpStatusCode API mismatch, corrected directly at the ProblemDetail constructor call. Subsequent verification results are recorded as they run.

Proposed defaults remain documented in the design rather than represented as user-supplied business rules. Source policy examples inform generic fields only; demo records are fictional.

## Verification and review on 2 December 2026

The first complete API journey ran over real HTTP sessions against the Docker backend and PostgreSQL. Submission, assignment, review, an information request and response, approval, Kafka publication, the external simulator and settlement all succeeded. Restarting the simulator and replaying the same request left exactly one simulated payment and one settlement audit event.

An independent read-only review found six important gaps. Each received a failing regression test before its fix: queue starvation behind 100 ineligible claims; missing version increment on delayed automatic assignment; malformed simulator records blocking later payments; internal payment failure status leaking to claimants; evidence reuse overwriting an earlier request association; and missing role-specific successful response schemas in OpenAPI. The resulting suite passed 17 Java tests and 2 Python simulator tests. Java source was formatted with Google Java Format through Spotless.

The queue now bounds work separately for each market and claim type. Initial submission retains version zero; assignment after submission increments it. Claimants continue to see pending payment while staff see failure details. Evidence request links are additive through a migration-backed join table. Simulator decoding occurs inside a per-record handler that publishes malformed records to a dead-letter topic before acknowledging them.

Two minor review findings are deferred: the staff allowedActions list does not yet advertise estimate/internal-note operations, although their routes work; Swagger marks Idempotency-Key required for start-review and information-request creation even though those two endpoints accept requests without it. The API guide gives the actual requirements. These are metadata follow-ups before generating the Angular client.

Full-load performance, forced process termination during file writes, and production payment reconciliation were not tested. The implementation is local and backend-first; no frontend or public deployment was attempted. The payment simulator uses its own SQLite volume rather than the optional separate PostgreSQL schema discussed in the design, so it cannot access or mutate application records.

Final live regression: a malformed Kafka request was published to payments.requested.v1.DLT, and the following valid API-created claim completed settlement. Spotless formatting check passed. The reviewed work remains on codex/claims-backend without a push or merge.

## Angular preview on 2 December 2026

The user approved seeing a working UI outcome based on the supplied Dribbble reference. Added an Angular 21 interface with navy navigation, a white claims workbench, status badges, responsive mobile claim cards and a detail panel. The local demo switcher selects seeded sessions; it is intentionally not a production sign-in screen. The development proxy preserves same-origin session cookies and CSRF headers. The frontend does not bypass backend permissions or invent claim amounts, assignments or progress percentages.

Implemented linked policies and claim submission, public conversations, document upload/download controls, information responses, review/estimate/decision actions, manager reassignment, team capacity and qualifications, and currency-separated exposure reports. Polling runs in open detail panels every 15 seconds while visible and outside active action forms. API summaries keep the main table free of per-row detail requests. Fictional scenarios were added through the API using repeatable creation keys.

Verified in the browser: claimant policy selection and submission; a shared message; assigned officer review and information request; claimant response returning the claim to review; officer approval for a fictional THB 4,500 assessment; Awaiting payment followed by Settled from the existing external simulator; manager capacity save and reporting. Desktop and 390px mobile layouts were visually inspected. Browser error logs were empty after these flows. Upload/download controls, qualification changes, reassignment and every market were not separately exercised in this UI pass; backend checks for these operations are recorded above.

An independent review identified concurrent filter responses overwriting current data, an in-flight poll replacing a decision's reviewed version, activity history truncating at 100 entries and missing dialog accessible names. Fixed with per-load sequence guards, captured action versions plus poll/form isolation, complete paged activity retrieval and aria-labelledby. The reviewer confirmed all findings resolved and independently passed the five helper tests, including the conversation beyond 100 entries regression. Build output is about 270 kB raw / 73 kB estimated transfer. No full-load benchmark was run. The preview uses all-pages history loading; explicit history pagination is a future scaling improvement.

The local preview remains on codex/claims-backend with no push, merge or public hosting. Run instructions are in README. The development server uses 127.0.0.1:4200; Docker continues to provide the backend, database, Kafka and payment simulator.
