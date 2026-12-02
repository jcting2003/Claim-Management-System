# Assessment submission guide

This repository contains a locally runnable claims platform, its development history, and the [AI working journal](ai-journal.md). Start with the [README](../README.md) for setup and demo accounts.

## Get the submitted version

Clone the submission branch explicitly; the default branch may contain only the initial project:

```powershell
git clone --branch codex/claims-backend https://github.com/jcting2003/Claim-Management-System.git
cd Claim-Management-System
docker compose --profile demo up -d --build
```

Wait for http://localhost:18080/actuator/health to return UP. In a second terminal, from the repository root:

```powershell
cd frontend
npm ci
npm start
```

Open http://127.0.0.1:4200. Docker Desktop must use Linux containers. The frontend was verified with Node 20.19.2. Initial image and dependency downloads require internet access. Ports 18080, 15432 and 4200 must be available. All exposed services bind to localhost; the application is not publicly hosted.

## Five-minute walkthrough

1. Select Thailand and the claimant demo account. Select a linked motor policy and report a fictional collision dated within the policy's 2026 coverage period. No requested payout is entered.
2. Review the document checklist. Supply evidence or declare required items for later upload. Submit and note the claim reference.
3. Select the assigned officer's demo account. Open the claim, begin review and request additional information. Select the claimant to respond, then return to the assigned officer.
4. Review the documents. Required items must be accepted or explicitly waived with a reason before approval. Approve with a fictional assessed amount and explanation. The external simulator processes the Kafka payment request; the claim then becomes Settled.
5. Select the manager account to inspect team workload, reassignment controls, performance and currency-separated outstanding exposure. Select another market to demonstrate scoped access.

The selector deliberately allows choosing seeded demonstration identities without a password. The backend still applies role, ownership, assignment, qualification and market checks. It is enabled only in the local profile and is not production identity verification.

A repeatable API walkthrough is available from the repository root:

```powershell
./scripts/api-walkthrough.ps1
```

That script creates one fictional claim, demonstrates an information exchange, records explicit document waivers for the demo, approves it and waits for Kafka settlement. Optional sample claims can be populated with ./scripts/seed-preview.ps1. A fresh database contains seeded accounts and policies; it does not require existing sample claims.

## Requirements and evidence

| Brief requirement | Implementation or evidence |
| --- | --- |
| Meaningful development history | Incremental commits covering backend, review fixes, Angular, documents and account selection |
| Locally runnable application | Docker Compose backend, PostgreSQL, Kafka and isolated payment simulator; Angular development server |
| AI working journal | docs/ai-journal.md records direction, accepted suggestions, challenged decisions, fixes and omissions |
| Claimant journey | Policy-linked submission, tracking, messages, evidence and explicit information responses |
| Staff journey | Qualified assignment, review, assessment, approval/rejection and event-driven settlement |
| Team visibility | Workload, decision performance, estimates and exposure separated by currency |
| Both user types in Angular | One role-aware Angular workspace |
| REST and Kafka | REST for immediate user actions; Kafka for the asynchronous external payment boundary |

## Decisions to discuss

- One modular backend keeps claim decisions, history and the payment outbox in one database transaction. Domain packages separate responsibilities without unnecessary distributed services.
- REST gives users immediate validation and responses. Kafka decouples payment completion from the approval request and accommodates delayed results.
- A transactional outbox and deduplicated payment processing handle retry and duplicate delivery. Transport is not claimed to be exactly once.
- Server-side access rules prevent a selected claimant from reading another claimant's claim or a staff member from crossing markets. If-Match protects against stale decisions.
- Claimants describe incidents; qualified staff assess amounts. The prototype does not interpret real policy wording or calculate a universal payout tariff.

## Scope limits

This is an assessment prototype, not a finished insurance platform. It uses fictional policies and document guidance, seeded demo identities and simulated full payments. It omits real payment processing, production identity integration, malware scanning, partial settlements, appeals, email and automatic policy interpretation. Full-load performance has not been benchmarked. The journal records UI scaling and minor metadata limits.

Prior commits and journal entries document earlier iterations. Current setup and API instructions take precedence over historical planning records. The assessment's time cap and the candidate's ability to explain the submitted code remain the candidate's responsibility; commit timestamps do not measure total effort.

Dependency audit on 2 December 2026: no production dependency findings; 11 development-tool findings remain (1 high, 10 moderate) after compatible tooling patches. See the AI journal for affected packages and the decision to avoid forced incompatible upgrades.

