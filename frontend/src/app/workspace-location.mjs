const key = "assure.workspace.v1";
function normalize(value) {
  const raw = value && typeof value === "object" ? value : {};
  const role = ["manager", "motor", "property", "claimant"].includes(raw.role)
    ? raw.role
    : "manager";
  const screens =
    role === "claimant"
      ? ["claims", "policies"]
      : role === "manager"
        ? ["claims", "team", "reports"]
        : ["claims"];
  return {
    market: ["th", "hk", "id", "nz", "kr", "tw"].includes(raw.market)
      ? raw.market
      : "th",
    role,
    screen: screens.includes(raw.screen) ? raw.screen : "claims",
    status: [
      "SUBMITTED",
      "UNDER_REVIEW",
      "INFORMATION_NEEDED",
      "APPROVED",
      "REJECTED",
      "SETTLED",
    ].includes(raw.status)
      ? raw.status
      : "",
    assignment:
      role === "claimant"
        ? ""
        : (["motor", "property"].includes(role)
              ? ["", "mine", "unassigned"]
              : ["", "unassigned"]
            ).includes(raw.assignment)
          ? raw.assignment
          : ["motor", "property"].includes(role)
            ? "mine"
            : "",
    page:
      Number.isInteger(raw.page) && raw.page >= 0 && raw.page <= 100000
        ? raw.page
        : 0,
    search: typeof raw.search === "string" ? raw.search.slice(0, 200) : "",
    claimId:
      typeof raw.claimId === "string" &&
      /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(raw.claimId)
        ? raw.claimId
        : null,
    claimTab: ["overview", "messages", "documents"].includes(raw.claimTab)
      ? raw.claimTab
      : "overview",
  };
}
export function readWorkspace(storage) {
  try {
    return normalize(JSON.parse(storage.getItem(key)));
  } catch {
    return normalize(null);
  }
}
export function writeWorkspace(storage, location) {
  try {
    storage.setItem(key, JSON.stringify(normalize(location)));
  } catch {
    /* Navigation still works when browser storage is unavailable. */
  }
}
