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

test("ambiguous uploads retry the original file, key and requirement", async () => {
  const entry = {
    file: { name: "a.pdf" },
    key: "retry-key",
    code: "PHOTO",
    status: "queued",
  };
  const draft = { claim: null, documents: [entry] };
  const attempts = [];
  const upload = async (id, file, metadata) => {
    attempts.push([id, file, metadata?.key, metadata?.code]);
    if (attempts.length === 1) throw new Error("Connection lost");
  };
  const create = async () => ({ id: "claim-1" });
  assert.equal(await submitWithDocuments(draft, create, upload), false);
  assert.equal(
    await submitWithDocuments(draft, () => assert.fail(), upload),
    true,
  );
  assert.deepEqual(
    attempts,
    Array(2).fill(["claim-1", entry.file, "retry-key", "PHOTO"]),
  );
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

test("sequential uploads carry returned versions and refresh after an ambiguous response", async () => {
  const { checklistUploader } = await import("./submission.mjs");
  assert.equal(typeof checklistUploader, "function");
  let version = 4;
  const versions = [],
    keys = [],
    reads = [];
  const api = {
    get: async () => {
      reads.push(version);
      return { version, items: [{ id: "item", code: "A" }] };
    },
    upload: async (id, file, itemId, v, key) => {
      versions.push(v);
      keys.push(key);
      version++;
      if (key === "b" && versions.length === 2) throw Error("response lost");
      return { claimVersion: version };
    },
  };
  const upload = checklistUploader(api);
  for (const key of ["a", "b", "b", "c"]) {
    try {
      await upload("claim", {}, { code: "A", key });
    } catch (e) {
      assert.equal(e.message, "response lost");
    }
  }
  assert.deepEqual(versions, [4, 5, 6, 7]);
  assert.deepEqual(reads, [4, 6]);
  assert.deepEqual(keys, ["a", "b", "b", "c"]);
});
