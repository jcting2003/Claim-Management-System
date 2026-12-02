export function validateDocuments(files) {
  if (files.length > 10) return "You can add up to 10 files per claim.";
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
      await upload(draft.claim.id, entry.file);
      entry.status = "uploaded";
    } catch (error) {
      // Uploads have no idempotency contract: a lost response may still mean success.
      entry.status =
        error.status >= 400 && error.status < 500 ? "failed" : "uncertain";
      entry.error =
        entry.status === "uncertain"
          ? "Upload not confirmed. Check this claim’s Documents before adding this file again."
          : error.message || "This file could not be uploaded.";
    }
    onChange();
  }
  return draft.documents.every((entry) => entry.status === "uploaded");
}
