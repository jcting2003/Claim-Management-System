export function declarations(items, documents, deferred) {
  const result = [];
  for (const { code, required } of items) {
    if (!required) continue;
    const supplied = documents.some((d) => d.code === code);
    if (!supplied && !deferred[code]) return null;
    result.push({ code, intent: supplied ? "UPLOAD_NOW" : "UPLOAD_LATER" });
  }
  return result;
}
export function destination(n) {
  if (n.kind.startsWith("DOCUMENT_"))
    return { id: n.claimId, tab: "documents", requirementId: n.requirementId };
  return { id: n.claimId, tab: "messages" };
}
export function questionDraft(existing, title, filename) {
  return (
    (existing ? existing + "\n\n" : "") +
    "I have a question about " +
    title +
    (filename ? " (" + filename + ")" : "") +
    ": "
  );
}

export async function uploadEvidence(api, claimId, form) {
  return api.upload(
    claimId,
    form.file,
    form.item.id,
    form.version,
    form.key,
    form.target?.id,
  );
}
