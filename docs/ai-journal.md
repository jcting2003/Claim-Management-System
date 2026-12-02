# AI working journal

## Design discussion

The user directed the design toward easy submission, shared comments, automatic assignment with manager override, one team per market, capability-based overflow, company-assessed payouts, and an external payments department. The user chose Java, a modular backend, PostgreSQL and Docker, then explicitly prioritised backend delivery before UI.

Accepted: domain modules and explicit state transitions; Kafka at the payment boundary; seeded fictional policies attached to claimants. Challenged: claimant-entered requested payout (removed); mandatory manager approval (removed); claims staff recording payment manually (replaced by external confirmation). Deferred: super admin, real payments, live chat and frontend implementation.

## Implementation approach

The user asked to begin after receiving the design. Work is isolated on codex/claims-backend. Java and Maven are absent on the host, so builds use the official Maven Java 21 container. Docker Desktop temporarily restarted during setup; no project code change was needed.

Use explicit JDBC SQL for visible query behaviour and transactional boundaries. Avoid a generic workflow engine or automatic policy interpretation. Keep domain validation separately testable and HTTP access rules independently verified.

Initial rule tests failed because the rule classes did not yet exist. Dependency resolution succeeded. First compilation exposed an HttpStatusCode API mismatch, corrected directly at the ProblemDetail constructor call. Subsequent verification results are recorded as they run.

Proposed defaults remain documented in the design rather than represented as user-supplied business rules. Source policy examples inform generic fields only; demo records are fictional.
