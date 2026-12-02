const assert = require("node:assert/strict");
const test = require("node:test");
const { readFileSync } = require("node:fs");
const ts = require("typescript");

// Load the actual decorated components in this isolated Node test process.
require.extensions[".ts"] = (module, filename) => {
  const { outputText } = ts.transpileModule(readFileSync(filename, "utf8"), {
    compilerOptions: {
      target: ts.ScriptTarget.ES2022,
      module: ts.ModuleKind.CommonJS,
      experimentalDecorators: true,
    },
  });
  module._compile(outputText, filename);
};
require("@angular/compiler");
const { Injector, runInInjectionContext } = require("@angular/core");
const { ApiService } = require("./api.service.ts");
const { NewClaimComponent } = require("./new-claim.component.ts");
const { ClaimDetailComponent } = require("./claim-detail.component.ts");

function component(Type, api) {
  const injector = Injector.create({
    providers: [{ provide: ApiService, useValue: api }],
  });
  return runInInjectionContext(injector, () => new Type());
}

for (const version of ["original", "revised"]) {
  test(
    "create conflict retains inputs through a failed preview GET and retry with " +
      version +
      " guidance",
    async () => {
      let reads = 0;
      const api = {
        get: async () => {
          if (++reads === 1) throw Error("Connection lost");
          return { version, items: [] };
        },
      };
      const view = component(NewClaimComponent, api);
      view.policyId = "policy";
      view.category = "THEFT";
      view.preview.set({ version: "original", items: [] });
      const entry = {
        file: { name: "photo.jpg" },
        code: "PHOTO",
        key: "original-key",
        status: "queued",
      };
      view.draft.documents = [entry];
      view.documents.set([entry]);
      view.deferred.REPORT = true;
      view.explanations.REPORT = "Requested";
      await view.uploadDocuments(async () => {
        throw Object.assign(Error("Checklist changed"), { status: 409 });
      });
      assert.equal(view.preview(), null);
      assert.equal(view.documents()[0], entry);
      assert.equal(view.deferred.REPORT, true);
      assert.equal(view.explanations.REPORT, "Requested");
      await view.loadPreview();
      assert.equal(view.preview().version, version);
      assert.equal(
        view.draft.documents[0],
        version === "original" ? entry : undefined,
      );
      assert.deepEqual(
        view.deferred,
        version === "original" ? { REPORT: true } : {},
      );
      assert.deepEqual(
        view.explanations,
        version === "original" ? { REPORT: "Requested" } : {},
      );
    },
  );
}
test("reselecting Documents during review keeps an in-flight poll from replacing the reviewed snapshot", async () => {
  let finish;
  const waiting = new Promise((resolve) => {
    finish = resolve;
  });
  const api = {
    get: async (path) => {
      if (path.endsWith("/document-checklist")) return waiting;
      if (path === "/claims/c") return { version: 2 };
      return { items: [], totalPages: 1 };
    },
  };
  const view = component(ClaimDetailComponent, api);
  view.claimId = "c";
  view.actor = { id: "officer", role: "OFFICER" };
  view.tab.set("documents");
  const reviewed = { version: 1, events: [] };
  view.claim.set({ version: 1 });
  view.checklist.set(reviewed);
  const poll = view.load(true);
  view.documentEditing = true;
  view.changeTab("documents");
  finish({ version: 2, events: [] });
  await poll;
  assert.equal(view.checklist(), reviewed);
  assert.equal(view.documentEditing, true);
  view.changeTab("overview");
  assert.equal(view.documentEditing, false);
});
