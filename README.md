# Claim Management System

A local, backend-first claims platform built with Java 21, Spring Boot, PostgreSQL and Kafka. One modular application handles policies, assignment, review, messaging, evidence, decisions and reporting. An isolated payment simulator stands in for another department.

## Documentation: where to find it and what it contains

All project documents are committed alongside the code in the **docs/** folder on the **codex/claims-backend** branch. If you are browsing GitHub, select that branch; the main branch contains only the initial commit.

For assessment review, start with the **submission guide** and **AI working journal**, then use the technical references as needed.

| Document and location | What it contains |
| --- | --- |
| [Submission guide — docs/submission-guide.md](docs/submission-guide.md) | Branch-specific clone and setup instructions, a short demo walkthrough, a mapping to the assessment requirements, architecture decisions, and known limitations. |
| [AI working journal — docs/ai-journal.md](docs/ai-journal.md) | The required AI collaboration log: what I asked the AI, what I accepted, challenged or overrode, and brief reasons. Includes the shared conversation reference, running implementation notes, verification results, and proposals that were not implemented. |
| [API guide — docs/api.md](docs/api.md) | REST endpoints, password-free demo account selection, request and response conventions, permissions, validation, document checklists, notifications, and error codes. |
| [Payment events — docs/events.md](docs/events.md) | Kafka payment-request and result contracts, event examples, duplicate handling, and failure/recovery behaviour. |
| [Platform design — docs/superpowers/specs/2026-12-02-claims-platform-design.md](docs/superpowers/specs/2026-12-02-claims-platform-design.md) | Architecture, roles, data model, claim lifecycle, assignment rules, reporting, payment integration, assumptions, and scope boundaries. |
| [Document checklist design — docs/superpowers/specs/2026-12-02-document-checklist-design.md](docs/superpowers/specs/2026-12-02-document-checklist-design.md) | Evidence requirements, upload-later declarations, staff acceptance/rejection, replacement history, alerts, and the claim-approval gate. |
| [Backend plan — docs/superpowers/plans/2026-12-02-backend.md](docs/superpowers/plans/2026-12-02-backend.md) | The backend implementation sequence and planned verification for the core claim journey. |
| [Angular plan — docs/superpowers/plans/2026-12-02-angular-preview.md](docs/superpowers/plans/2026-12-02-angular-preview.md) | The frontend implementation plan for claimant, officer, and manager experiences. |
| [Checklist plan — docs/superpowers/plans/2026-12-02-document-checklist.md](docs/superpowers/plans/2026-12-02-document-checklist.md) | The implementation steps and regression checks for tracked evidence and document review. |
| [Demo account plan — docs/superpowers/plans/2026-12-02-demo-accounts.md](docs/superpowers/plans/2026-12-02-demo-accounts.md) | The change from password-based demo access to local account selection, while retaining sessions, CSRF, and role/ownership checks. |

The specs and plans record design and implementation decisions; they can include proposed or deferred work. Use this README and the API guide for current behaviour, and the journal for what was actually implemented and verified. Earlier journal entries describe the state at that point in development.

## Run locally

Start Docker Desktop with Linux containers. Java and Maven do not need to be installed on the host.

```powershell
docker compose --profile demo up -d --build
docker compose logs -f backend
```

Backend: [localhost:18080](http://localhost:18080). API documentation: [Swagger UI](http://localhost:18080/swagger-ui/index.html). Health: [health endpoint](http://localhost:18080/actuator/health).

### Angular preview

With the Docker backend running, use Node 20.19 or newer supported by Angular 21:

```powershell
cd frontend
npm ci
npm start
```

Open [the claims workspace](http://127.0.0.1:4200). The labelled local demo switcher selects seeded accounts for each market and role. Start with Thailand; use the optional seed script below if you want sample claims. Claimants have linked policies, submission, progress, evidence and conversation. Assigned officers review and decide claims; managers see team workload, qualifications, capacity and reports. The same-origin development proxy forwards requests to port 18080 and preserves session/CSRF protection.

Optionally populate varied fictional Thailand claims with `./scripts/seed-preview.ps1` from the repository root. Stable creation keys prevent duplicate preview claims on reruns; no existing claims are deleted. These are demonstration scenarios, not policy advice.

Run `npm test` and `npm run build` in `frontend` to verify the UI. Open claim panels poll every 15 seconds while the page is visible; action forms retain their reviewed version. Search is explicitly limited to the current page. Conversations and activity load all API pages for this prototype; a paginated history UI is a future scaling improvement.

Refreshing restores the last demo market, role, screen, filters, list page and open claim/tab in the same browser. Navigation preferences use local storage; unsent form contents and uploaded files are not saved there. Invalid or unavailable browser storage falls back to the default workspace.

New claims use an incident-specific document checklist. Claimants can upload against a requirement or mark it as not ready and supply it later. Assigned qualified officers accept or reject files with feedback; rejected files can be replaced while retaining their history. Required items must be accepted or explicitly waived with a recorded reason before claim approval. Document alerts use the existing unread inbox and 15-second poll. Ask PIC opens an editable message in the claim conversation and does not send it automatically.

Checklist templates are fictional demonstration guidance configured in `backend/src/main/resources/document-templates.json`; they are not verified requirements for all six markets. Each claim keeps its own snapshot. Claims created before this feature retain a legacy checklist without retroactive mandatory requirements. New API clients must provide the checklist version and declarations described in `docs/api.md`.

The first build downloads dependencies and images. Wait for the backend startup message. PostgreSQL listens on localhost:15432 for local tooling; Kafka and the simulator have no host ports. Named volumes preserve database data, evidence, broker state and simulator deduplication records.

```powershell
# Actual HTTP submission, review, information exchange, approval and Kafka settlement
./scripts/api-walkthrough.ps1

# Java unit and PostgreSQL integration tests in an isolated tests schema
docker compose run --rm tests mvn -B test

# Check source formatting
docker compose run --rm tests mvn -B spotless:check

# Stop without deleting persistent data
docker compose --profile demo down
```

Do not add `-v` to a normal shutdown; it deletes persistent data. Stop the simulator before approving a claim to demonstrate Approved awaiting payment, then restart it to process the queued request.

## Demo accounts

Select a fictional demo account using the market and role switcher. No password is required. Selection is available only under the `local` profile; server-side role, ownership and market checks still apply.

| Demo account | Role |
| --- | --- |
| th.claimant | Own motor and property policies |
| th.other | Another claimant for access-isolation checks |
| th.motor | Qualified officer with motor specialism |
| th.property | Qualified property officer and motor backup |
| th.trainee | Officer in training, ineligible for live claims |
| th.manager | Thailand team manager |

Replace `th` with `hk`, `id`, `nz`, `kr`, or `tw` for other markets. Demo policies cover the 2026 calendar year. Claimants select linked policies and supply incident details, never a requested payout. Data and policy summaries are fictional and branding is neutral.

## Behaviour

- Assignment prefers qualified specialists, then qualified backups below capacity. Queued claims are periodically reconsidered.
- Information requests have explicit responses. General comments do not change claim status.
- Assigned qualified officers decide claims; managers control team qualifications, capacity and reassignment.
- Internal notes and provisional estimates are excluded from claimant responses.
- Approval and the payment outbox share a transaction. Payment confirmations are verified and deduplicated before settlement.
- Authorised evidence downloads; JPEG, PNG and PDF uploads, maximum 10 MiB each and 10 files per claim.
- Exposure reports separate currencies and identify unestimated claims.
- Selected-account sessions and CSRF protect writes. Claim changes require If-Match; retriable commands use Idempotency-Key.

## Code organisation

Java packages under `backend/src/main/java/com/example/claims` separate identity, policies, claims, assignment, communication, attachments, payments and reporting. Explicit JDBC queries make transaction boundaries and query behaviour visible. Flyway owns schema evolution. The Python simulator uses its own SQLite volume and has no access to the claims database; it is test infrastructure, not another claims service.

## Limits

This local assessment prototype does not include real payments, automated policy interpretation, appeals, partial payments, email, WebSocket live chat, production identity integration or antivirus scanning. The account switcher and single-node infrastructure are for local use only. Anyone with access to this local demo can select a seeded account; this is not production identity verification. The full-load performance target in the design has not been benchmarked. The journal records actual verification results.

The API uses SQL projections and dynamic response maps rather than a generated Angular client. Explicit OpenAPI input schemas and the API guide define the frontend boundary; `frontend/src/app/models.ts` supplies the typed client models.
