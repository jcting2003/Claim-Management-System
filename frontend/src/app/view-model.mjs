const labels = {
  SUBMITTED: "Submitted",
  UNDER_REVIEW: "In review",
  INFORMATION_NEEDED: "Information needed",
  APPROVED: "Awaiting payment",
  SETTLED: "Settled",
  REJECTED: "Rejected",
};
export const statusLabel = (status) => labels[status] ?? status;
export const nextStep = (status) =>
  ({
    SUBMITTED: "Review to begin",
    UNDER_REVIEW: "Assessment in progress",
    INFORMATION_NEEDED: "Response needed",
    APPROVED: "Payments team",
    SETTLED: "Payment completed",
    REJECTED: "Decision available",
  })[status] ?? "View claim";
export const mayDecide = (actor, claim) =>
  actor?.role === "OFFICER" &&
  actor.id === claim?.assigneeId &&
  claim.status === "UNDER_REVIEW";
export const visibleTabs = (role) =>
  role === "CLAIMANT"
    ? ["claims", "policies"]
    : role === "MANAGER"
      ? ["claims", "team", "reports"]
      : ["claims"];
export const filterClaims = (rows, query) =>
  rows.filter((row) =>
    `${row.reference} ${row.claimType}`
      .toLowerCase()
      .includes(query.trim().toLowerCase()),
  );
