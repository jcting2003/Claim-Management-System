# Password-free demo accounts

Goal: Replace credential sign-in with explicit local demo account selection while preserving session-based actor identity, CSRF, role, ownership and market checks.
Approved scope: User explicitly confirmed password-free role selection and removal of login references.
Keep historical migrations and journal entries as history; append a migration removing stored hashes and renaming the account identifier. Do not rewrite prior commits.
The existing AssignmentService.java change belongs to other ongoing work and is excluded.

1. Add regression tests for selecting and switching accounts, session rotation, CSRF, invalid/inactive accounts, no role injection, and non-local profile rejection. Run red.
2. Replace form authentication with POST /demo/session accepting accountCode. Resolve seeded identities and roles on the server; rotate session and CSRF, explicitly save the security context. Disable form/basic authentication and generated default credentials. Restrict selector controller to local profile.
3. Update Angular service, scripts, OpenAPI, README and API guide. Remove password seeds and add V7 migration. Retain database service credentials, which are unrelated to user sign-in.
4. Run backend and frontend tests, formatting and build; rebuild local backend and run actual HTTP walkthrough. Review changes and commit only this task's files.
5. Refresh source ZIP and full-history bundle with verification notes.
