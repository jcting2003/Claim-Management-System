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

## Optional documents and reply alerts on 2 December 2026

Added optional documents directly to claim submission, with PDF/JPEG/PNG and 10-file/10-MiB limits, file listing and removal. Submission creates the claim once and then uploads selected files. Partial failures preserve the created claim and successful uploads. Known failures can be retried; ambiguous network/server failures require checking the claim Documents view before resubmission to avoid silently duplicating evidence. The backend remains the authority for content signatures and limits.

Added scoped unread reply notifications for shared messages and information-request exchanges. Read receipts persist per account through Flyway V5. A 15-second visible-page poll drives the red badge and popup; opening displayed conversation entries clears their receipts. Internal notes, own replies and inaccessible claims are excluded. An independent review found read clearing missing on normal conversation entry and a stale poll overwriting read state; both received regression coverage and fixes. The reviewer confirmed no remaining important issues. Minor limitation: switching from internal notes back to shared conversation may take the next poll to clear newly displayed reply receipts.

Verification: 20 backend tests and 11 frontend tests passed; production frontend build passed. Browser verification confirmed a real claim submission with optional PNG evidence, the uploaded file in Documents, a claimant reply appearing in the officer unread list, and the unread count decreasing when the officer opened Conversation normally. All data used for these checks was fictional. Browser file upload initially received an empty file from the isolated execution temp path; using a host temporary fixture resolved the test harness issue.

Policy-based payout research is a design discussion, not an implemented calculation change. Chubb Thailand Flexi Home Shield Plus brochure distinguishes plan sums insured, a flood sublimit (10% of sum insured), and a water-damage deductible; these are not universal fixed payouts. Chubb Thailand motor claims guidance describes assessing repair scope and applicable excess. ICNZ explains replacement/indemnity, sum insured and agreed/market value. Proposed next step: policy-specific settlement rules and a transparent assessed-loss calculation, with fixed payouts only for actual fixed-benefit covers. No six-market universal tariff or automatic adjudication was introduced.

Research sources:
- https://www.chubb.com/content/dam/chubb-sites/chubb-com/th-en/personal/flexi-home-shield-plus/leaflet_flexi_home_plus_en_final260924.pdf
- https://www.chubb.com/content/dam/chubb-sites/chubb-com/th-en/claims/motor-customer-claims-guidance/documents/pdf/aw-mychubb-brochure-39.6x21-cm-en_01-03-24.pdf
- https://www.icnz.org.nz/individuals/the-basics/
- https://www.icnz.org.nz/individuals/motor/
The final live notification check sent a second fictional claimant message through a separate HTTP session while the officer queue stayed open. Within the polling interval, the popup and red badge appeared; View claim opened the conversation containing that reply.

## Workspace restoration on 2 December 2026

Refresh restores the last demo role and market, navigation screen, claim filters/search/list page, and open claim/tab using versioned browser local storage. Saved values are validated against supported roles and screens; credentials, messages, document contents and unsent forms are excluded. Unavailable or malformed storage falls back safely. Restoring a list page beyond the current result count loads the last available page. Claim details still load through the authenticated API.

Verification: all 15 frontend tests and the production build passed. Browser reload checks confirmed claimant My policies, motor officer identity, the open claim Conversation tab, the In review filter, a closed claim staying closed, and Hong Kong SAR market selection. Returned the preview to the Thailand motor officer queue. No backend changes or public deployment.

## Document checklists and evidence review on 2 December 2026

The user approved a tracked checklist with explicit upload-later declarations, assigned-officer document acceptance/rejection, re-upload alerts and contextual PIC questions, including a server-side claim approval block. Added backend template previews and claim snapshots, requirement-linked files, review/replacement history and reasoned waivers. New claims require incident category, template version and declarations; old claims retain a legacy checklist rather than retroactive mandatory evidence. Templates are fictional demo guidance. The Angular submission and Documents flows use the same API state and capture versions while staff review evidence. Ask about this document prepares an editable shared-conversation draft and never sends automatically.

Backend verification passed 29 tests, including private access, stale versions, keyed upload replay, stream-only upload reads, file caps, replacement associations, snapshot stability across catalogs, upgrade from V5 and approval racing a waiver change. Frontend verification passed 23 tests and the production build, including actual component regressions for a failed preview after a creation conflict and reselecting Documents during an in-flight poll. Independent task reviews identified and resolved the full-file upload buffer, missing snapshot regression, queue-loss recovery and polling-form isolation issues. The final feature review is recorded below when complete.

The live Docker backend migrated public schema V5 to V6 without resetting volumes and returned health UP. The updated API walkthrough created fictional CLM-2026-000014, explicitly waived its demo requirements with reasons, approved it and received simulated settlement. The preview seed script was checked offline for new declarations and replay of prior sample claims.

Browser verification created fictional CLM-2026-000015 with a damage image and deferred quotation explanation, then reloaded its saved checklist. The assigned motor officer started review; approval was visibly disabled. Rejecting the image required feedback, produced a claimant alert focused on its requirement and allowed a targeted replacement while retaining the original. A separate officer API session rejected the fictional quotation while the claimant queue remained open; the popup and unread badge appeared during the polling interval. After replacement and acceptance of both required files, the UI enabled approval. This claim remains under review for demonstration. Ask PIC produced an editable draft without a message being sent. The manager could inspect the checklist without accept/reject/waiver controls. All evidence and incidents used in verification were fictional.

These changes do not implement the separately discussed policy-based settlement calculation or saved submission drafts. No push, merge or public deployment was performed.

The final integrated review found a mismatch possible between parallel claim and checklist reads. Approval now requires equal versions when opening and submitting, captures that coherent version, and provides a reload action when reads disagree. Component regressions reproduced both mismatch directions and verified that no approval request is sent against older displayed evidence. Final verification passed 27 frontend tests, 29 backend tests, the production build and backend formatting. The fix wave also removed the ignored clear-deferral reason input, documented document notifications, logged failed evidence cleanup, preserved original seed-client conflicts, and capped the drawer to the available screen width. At a 390px viewport the drawer now measured x=0 and width=375, matching the client area; the viewport was then reset.

Existing Mockito/SpringDoc development warnings were retained; future runtime upgrades may require dependency changes. A broader dashboard overflow redesign was deferred: the checklist drawer was corrected, but intermediate desktop widths may still show page-level horizontal scrolling. The claim approval form was verified available for the coherent accepted checklist, then cancelled without deciding the test claim.

The final scoped reviewer confirmed all six findings addressed with no new issues. The final backend image was started, health returned UP, and browser reload restored the claimant's accepted checklist. Changes remain local on codex/claims-backend. The temporary implementation-review workspace was removed after its verification and decisions were recorded here.

## Password-free demo selection on 2 December 2026

The user asked to remove login content and code, then confirmed replacing credential sign-in with a password-free demo role selector while retaining role permissions. Replaced the old flow with local-profile-only POST /demo/session. The selected account is resolved from active seeded records; caller-supplied roles are ignored. Account changes replace the session and clear its CSRF token. Removed credential validation, the frontend password, password seed generation, and generated default user configuration. V7 removes stored password hashes and renames the identifier to account_code without changing previous migration checksums. Updated scripts, OpenAPI, the current design and user-facing docs. Earlier journal entries describe the earlier implementation and are retained as historical evidence.

Regression tests first failed because the selector route and client method did not exist. Added checks for persisted identity, switching accounts, session replacement, CSRF, foreign-policy isolation, role injection, invalid/inactive accounts and absence outside local mode. The V5 upgrade fixture now explicitly reproduces the old user-table shape before migration. An unrelated uncommitted AssignmentService change was present at task start and was left untouched.

Final verification: 32 backend tests and 28 frontend tests passed; Angular production build and Java formatting passed. The rebuilt local backend migrated existing data to V7 and returned health UP. The password-free HTTP walkthrough created CLM-2026-000017 and completed Kafka settlement. OpenAPI exposes /demo/session and no /auth/login. An independent read-only reviewer found only an outdated endpoint table; it was corrected. No functional review findings remained. Prior journal entries and immutable migrations retain history, but current executable code no longer validates or stores user passwords. Database service credentials remain necessary for PostgreSQL. No public hosting or remote submission occurred.

## Final submission preparation on 2 December 2026

The user requested a complete submission and confirmed that the recruiter wants a Git repository link. Restored the Git bundle into a separate checkout, installed frontend dependencies from its lockfile, passed all 28 frontend tests and the production build, and built a separate Docker Compose stack with fresh PostgreSQL/Kafka/simulator volumes. Health returned UP; fictional CLM-2026-000001 completed the full information-request, approval and Kafka settlement walkthrough. Both simulator tests also passed from the clean checkout. The 32-test backend suite and formatting had passed on the unchanged backend in the preceding verification.

The clean install reported development dependency advisories. Updated Angular CLI and build tooling from 21.2.26 to compatible patch 21.2.31 and ran the non-forced audit fix. Audit reports decreased from 16 (6 high) to 11 (1 high, 10 moderate), all in development tooling; production dependency audit reported zero. Remaining findings involve tar, glob/minimatch and CLI packaging dependencies. Avoided forced incompatible changes immediately before submission; npm's forced recommendation included downgrading the CLI to Angular 18. These are documented limitations, not a claim of a vulnerability-free development environment. The runtime Angular framework remains at its pinned version.

Added a reviewer guide with branch-specific clone instructions, a short walkthrough, requirement mapping and scope limits. Publishing is limited to the user's existing Git repository; no public application hosting is configured.

After the compatible tooling patch, all 28 frontend tests and the production build passed again. The user explicitly approved publishing the complete source and Git history to the existing public GitHub repository on codex/claims-backend.
