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

for (const [claimVersion, evidenceVersion] of [[9, 8], [8, 9]]) {
  test("approval stays closed for claim " + claimVersion + " and evidence " + evidenceVersion, async () => {
    const view = component(ClaimDetailComponent, {
      get: async (path) => {
        if (path === "/claims/c") return { id: "c", version: claimVersion };
        if (path.endsWith("/document-checklist"))
          return { version: evidenceVersion, approvalBlocked: false, events: [] };
        return { items: [], totalPages: 1 };
      },
    });
    view.claimId = "c";
    view.actor = { role: "OFFICER" };
    await view.load();
    view.begin("approve");
    assert.equal(view.action, "");
  });
}

test("an open approval cannot submit older evidence with a newer displayed claim", async () => {
  const sent = [];
  const view = component(ClaimDetailComponent, { send: async (...args) => sent.push(args) });
  view.claim.set({ id: "c", version: 8 });
  view.checklist.set({ version: 8, approvalBlocked: false });
  view.begin("approve");
  assert.equal(view.action, "approve");
  view.claim.set({ id: "c", version: 9 });
  await view.act();
  assert.deepEqual(sent, []);
});

test("an open approval sends its reviewed version and keeps the server conflict visible", async () => {
  let version;
  const view = component(ClaimDetailComponent, {
    send: async (_path, _method, _body, expectedVersion) => {
      version = expectedVersion;
      throw Error("Claim changed. Reload.");
    },
  });
  view.claim.set({ id: "c", version: 8 });
  view.checklist.set({ version: 8, approvalBlocked: false });
  view.begin("approve");
  await view.act();
  assert.equal(version, 8);
  assert.equal(view.action, "approve");
  assert.equal(view.error(), "Claim changed. Reload.");
});

test("demo selection uses account code and refreshes CSRF without passwords", async () => {
  const original = global.fetch;
  const calls = [];
  const actor = {id: "demo-user", role: "CLAIMANT", teamId: null};
  global.fetch = async (url, options) => {
    calls.push({url, options});
    return {ok: true, status: 200, json: async () => url.endsWith("/csrf") ? {token: "token-"+calls.length, headerName: "X-XSRF-TOKEN"} : actor};
  };
  try {
    const api = new ApiService();
    assert.deepEqual(await api.selectDemoAccount("th.claimant"), actor);
    assert.deepEqual(calls.map(c=>c.url), ["/api/v1/auth/csrf", "/api/v1/demo/session", "/api/v1/auth/csrf"]);
    assert.deepEqual(JSON.parse(calls[1].options.body), {accountCode: "th.claimant"});
    assert.equal(calls[1].options.headers["X-XSRF-TOKEN"], "token-1");
    await api.send("/claims", "POST", {});
    assert.equal(calls[3].options.headers["X-XSRF-TOKEN"], "token-3");
  } finally { global.fetch = original; }
});
