export function validateDocuments(files) {
  if (files.length > 10)
    return "You can add up to 10 files per document requirement.";
  for (const file of files) {
    if (!/\.(pdf|jpe?g|png)$/i.test(file.name))
      return `${file.name}: choose a PDF, JPG or PNG file.`;
    if (!file.size) return `${file.name} is empty. Please choose another file.`;
    if (file.size > 10 * 1024 * 1024)
      return `${file.name} exceeds the 10 MiB limit.`;
  }
  return "";
}
export async function submitWithDocuments(
  draft,
  createClaim,
  upload,
  onChange = () => {},
) {
  if (!draft.claim) {
    draft.claim = await createClaim();
    onChange();
  }
  for (const entry of draft.documents) {
    if (!["queued", "failed"].includes(entry.status)) continue;
    entry.status = "uploading";
    entry.error = "";
    onChange();
    try {
      await upload(draft.claim.id, entry.file, entry);
      entry.status = "uploaded";
    } catch (error) {
      entry.status = "failed";
      entry.error =
        error.message || "Upload could not be confirmed. Retry this file.";
    }
    onChange();
  }
  return draft.documents.every((entry) => entry.status === "uploaded");
}

export function checklistUploader(api) {
  let checklist;
  return async (id, file, entry) => {
    try {
      checklist ??= await api.get(`/claims/${id}/document-checklist`);
      const item = checklist.items.find((i) => i.code === entry.code);
      if (!item) throw Error("Document requirement unavailable.");
      const response = await api.upload(
        id,
        file,
        item.id,
        checklist.version,
        entry.key,
      );
      checklist.version = Math.max(checklist.version, response.claimVersion);
    } catch (error) {
      checklist = undefined;
      throw error;
    }
  };
}
