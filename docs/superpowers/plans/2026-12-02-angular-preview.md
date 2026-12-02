# Angular Claims Interface Implementation Plan

> Use superpowers:executing-plans for inline execution. The user approved the reference direction and requested a working first outcome.

**Goal:** A local Angular interface connected to the existing backend, using the approved navy sidebar and white workbench aesthetic.

**Architecture:** Typed API service handles session/CSRF and data. A shared shell hosts role-specific claims, policies and team views. Claim details combine a clear stage timeline, evidence, conversation and permitted officer actions. Same-origin proxy avoids CORS and keeps session cookies consistent.

**Spec:** Existing claims design plus the approved Dribbble reference direction: table-focused staff/manager experience and simpler claimant experience. No public hosting.

## Tasks

- [x] Establish Angular app, build configuration, typed models and API adapter. Test status/action helpers before implementation.
- [x] Implement responsive shell, real-data claims table and filters, claimant policies and submission flow, manager team/report views.
- [x] Implement detail panel, history/messages/evidence, information responses and staff decisions using version/idempotency contracts.
- [x] Build and run locally, test the claimant/staff journeys in the browser, inspect desktop and narrow layouts, correct observed issues.
- [x] Independent review, document verification and commit the local preview without pushing or merging.

## Review focus

Role changes must clear previous sensitive state; failed requests must remain visible; stale writes must require refresh; filters and pagination must describe actual scope; claimant views must never expose staff-only actions or estimates.

## Scope

Use seeded local demo accounts with an explicit role switcher, not a production identity flow. Show only real backend values, including empty states. Main overview is the claims workbench. Policies belong to claimants; team controls and exposure belong to managers. Use semantic HTML, keyboard-accessible controls and readable statuses. Backend access checks remain authoritative.
