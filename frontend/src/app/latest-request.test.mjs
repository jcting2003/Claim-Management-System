import test from "node:test";
import assert from "node:assert/strict";
import { LatestRequest } from "./latest-request.mjs";
test("a refresh after reading a reply supersedes an older unread poll", async () => {
  const gate = new LatestRequest();
  let finishOld;
  const old = gate.run(() => new Promise((resolve) => (finishOld = resolve)));
  const fresh = await gate.run(async () => ({ unread: 0 }));
  finishOld({ unread: 1 });
  assert.deepEqual(fresh, { unread: 0 });
  assert.equal(await old, null);
});
