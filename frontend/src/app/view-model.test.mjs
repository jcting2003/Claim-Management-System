import test from "node:test";
import assert from "node:assert/strict";
import {
  statusLabel,
  nextStep,
  mayDecide,
  visibleTabs,
  filterClaims,
} from "./view-model.mjs";
test("customer progress describes the business step, never a fictitious percentage", () => {
  assert.equal(statusLabel("APPROVED"), "Awaiting payment");
  assert.equal(nextStep("INFORMATION_NEEDED"), "Response needed");
});
test("decisions require the assigned officer and active review, not just a staff role", () => {
  const claim = { status: "UNDER_REVIEW", assigneeId: "a" };
  assert.equal(mayDecide({ id: "a", role: "MANAGER" }, claim), false);
  assert.equal(mayDecide({ id: "b", role: "OFFICER" }, claim), false);
  assert.equal(mayDecide({ id: "a", role: "OFFICER" }, claim), true);
});
test("customer navigation cannot expose team or reports", () => {
  assert.deepEqual(visibleTabs("CLAIMANT"), ["claims", "policies"]);
  assert.deepEqual(visibleTabs("MANAGER"), ["claims", "team", "reports"]);
});
test("search matches claim references without changing source records", () => {
  const rows = [
    { reference: "CLM-001", claimType: "MOTOR" },
    { reference: "CLM-002", claimType: "PROPERTY" },
  ];
  assert.equal(filterClaims(rows, "002").length, 1);
  assert.equal(rows.length, 2);
});
import { readPages } from "./pagination.mjs";
test("activity includes entries after the first page, including the latest message", async () => {
  const requested = [];
  const rows = await readPages(async (page) => {
    requested.push(page);
    return {
      items: page === 0 ? Array.from({ length: 100 }, (_, i) => i + 1) : [101],
      totalPages: 2,
    };
  });
  assert.deepEqual(requested, [0, 1]);
  assert.equal(rows.length, 101);
  assert.equal(rows.at(-1), 101);
});
