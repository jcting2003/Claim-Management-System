import test from "node:test";
import assert from "node:assert/strict";
import { validateDocuments, submitWithDocuments } from "./submission.mjs";

test("optional documents enforce count, format, empty-file and size limits", () => {
  const pdf = { name: "report.pdf", size: 128 };
  assert.equal(validateDocuments([]), "");
  assert.equal(
    validateDocuments([pdf, { name: "PHOTO.JPG", size: 10 * 1024 * 1024 }]),
    "",
  );
  assert.match(validateDocuments(Array(11).fill(pdf)), /10 files/);
  assert.match(
    validateDocuments([{ name: "large.png", size: 10 * 1024 * 1024 + 1 }]),
    /10 MiB/,
  );
  assert.match(validateDocuments([{ name: "empty.pdf", size: 0 }]), /empty/);
  assert.match(
    validateDocuments([{ name: "report.exe", size: 10 }]),
    /PDF, JPG or PNG/,
  );
});

test("submission without documents creates a claim normally", async () => {
  const draft = { claim: null, documents: [] };
  assert.equal(
    await submitWithDocuments(
      draft,
      async () => ({ id: "claim-1" }),
      async () => assert.fail("No upload expected"),
    ),
    true,
  );
  assert.equal(draft.claim.id, "claim-1");
});

test("retry after partial upload failure retains the claim and successful documents", async () => {
  const stored = [];
  let created = 0;
  let fail = true;
  const draft = {
    claim: null,
    documents: ["a.pdf", "b.png"].map((name) => ({
      file: { name },
      status: "queued",
      error: "",
    })),
  };
  const create = async () => {
    created++;
    return { id: "claim-1" };
  };
  const upload = async (id, file) => {
    assert.equal(id, "claim-1");
    if (file.name === "b.png" && fail)
      throw Object.assign(new Error("Rejected"), { status: 422 });
    stored.push(file.name);
  };
  assert.equal(await submitWithDocuments(draft, create, upload), false);
  assert.equal(draft.documents[0].status, "uploaded");
  assert.equal(draft.documents[1].status, "failed");
  fail = false;
  assert.equal(await submitWithDocuments(draft, create, upload), true);
  assert.equal(created, 1);
  assert.deepEqual(stored, ["a.pdf", "b.png"]);
});

test("an unconfirmed upload is not resent after a lost response", async () => {
  let uploads = 0;
  const draft = {
    claim: null,
    documents: [{ file: { name: "a.pdf" }, status: "queued", error: "" }],
  };
  const upload = async () => {
    uploads++;
    throw Object.assign(new Error("Connection lost"), { status: 0 });
  };
  await submitWithDocuments(draft, async () => ({ id: "claim-1" }), upload);
  await submitWithDocuments(
    draft,
    async () => assert.fail("Already created"),
    upload,
  );
  assert.equal(uploads, 1);
  assert.equal(draft.documents[0].status, "uncertain");
});

test("claim creation failure never uploads evidence", async () => {
  const draft = {
    claim: null,
    documents: [{ file: { name: "a.pdf" }, status: "queued", error: "" }],
  };
  await assert.rejects(
    submitWithDocuments(
      draft,
      async () => {
        throw new Error("Invalid incident");
      },
      async () => assert.fail("No claim yet"),
    ),
    /Invalid incident/,
  );
  assert.equal(draft.claim, null);
  assert.equal(draft.documents[0].status, "queued");
});
