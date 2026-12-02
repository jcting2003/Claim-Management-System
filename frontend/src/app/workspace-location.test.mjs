import test from "node:test";
import assert from "node:assert/strict";
import { readWorkspace, writeWorkspace } from "./workspace-location.mjs";

function storage() {
  let value = null;
  return { getItem: () => value, setItem: (_key, next) => (value = next) };
}
test("refresh restores the selected account, screen, filters and claim conversation", () => {
  const store = storage();
  const location = {
    market: "hk",
    role: "motor",
    screen: "claims",
    status: "UNDER_REVIEW",
    assignment: "mine",
    page: 2,
    search: "CLM-123",
    claimId: "a28ea516-085c-49b1-8b57-6a75c1a01fd0",
    claimTab: "messages",
  };
  writeWorkspace(store, location);
  assert.deepEqual(readWorkspace(store), location);
});
test("a claimant returns to policies without inheriting staff-only navigation", () => {
  const store = storage();
  writeWorkspace(store, { market: "th", role: "claimant", screen: "policies" });
  assert.equal(readWorkspace(store).screen, "policies");
  writeWorkspace(store, {
    role: "claimant",
    screen: "team",
    assignment: "mine",
  });
  assert.equal(readWorkspace(store).screen, "claims");
  assert.equal(readWorkspace(store).assignment, "");
});
test("invalid or unavailable storage cannot prevent startup", () => {
  assert.equal(readWorkspace({ getItem: () => "{broken" }).role, "manager");
  assert.equal(
    readWorkspace({
      getItem: () =>
        JSON.stringify({
          market: "invalid",
          role: "admin",
          page: -2,
          claimId: "not-an-id",
        }),
    }).claimId,
    null,
  );
  const blocked = {
    getItem: () => {
      throw Error("Blocked");
    },
    setItem: () => {
      throw Error("Full");
    },
  };
  assert.equal(readWorkspace(blocked).market, "th");
  assert.doesNotThrow(() => writeWorkspace(blocked, { role: "motor" }));
});
test("only navigation metadata is retained, never form contents or credentials", () => {
  const store = storage();
  writeWorkspace(store, {
    role: "claimant",
    password: "secret",
    description: "private incident",
    message: "private message",
    files: ["photo"],
  });
  assert.doesNotMatch(
    store.getItem(),
    /secret|private|photo|password|description|message|files/,
  );
});
