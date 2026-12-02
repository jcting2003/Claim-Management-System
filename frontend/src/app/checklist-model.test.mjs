import test from "node:test";
import assert from "node:assert/strict";
import * as model from "./checklist-model.mjs";
test("each required item needs a file or a deferral", () => {
  const rows = [
    { code: "A", required: true },
    { code: "B", required: true },
    { code: "OTHER", required: false },
  ];
  assert.equal(model.declarations(rows, [{ code: "A" }], {}), null);
  assert.deepEqual(model.declarations(rows, [{ code: "A" }], { B: true }), [
    { code: "A", intent: "UPLOAD_NOW" },
    { code: "B", intent: "UPLOAD_LATER" },
  ]);
});
test("document alerts open the relevant item and chat alerts open Conversation", () => {
  assert.deepEqual(
    model.destination({
      kind: "DOCUMENT_REJECTED",
      claimId: "c",
      requirementId: "r",
    }),
    { id: "c", tab: "documents", requirementId: "r" },
  );
  assert.equal(
    model.destination({ kind: "RESPOND", claimId: "c" }).tab,
    "messages",
  );
});
test("asking about a rejected file appends context to an unsent draft", () => {
  assert.equal(
    model.questionDraft("Existing question", "Damage photos", "photo.jpg"),
    "Existing question\n\nI have a question about Damage photos (photo.jpg): ",
  );
});

test("replacement uploads retain their selected item and rejected file across retry", async () => {
  const seen = [];
  const file = { name: "repair.pdf" };
  const api = {
    upload: async (...args) => {
      seen.push(args);
      if (seen.length === 1) throw Error("lost response");
    },
  };
  const f = {
    file,
    item: { id: "repair" },
    target: { id: "rejected-file" },
    version: 12,
    key: "same-key",
  };
  await assert.rejects(model.uploadEvidence(api, "claim", f), /lost response/);
  await model.uploadEvidence(api, "claim", f);
  assert.deepEqual(
    seen,
    Array(2).fill(["claim", file, "repair", 12, "same-key", "rejected-file"]),
  );
});
