// Activity is ordered oldest first by the API; do not silently hide later pages.
export async function readPages(fetchPage) {
  const first = await fetchPage(0);
  const items = [...first.items];
  for (let page = 1; page < first.totalPages; page++) {
    items.push(...(await fetchPage(page)).items);
  }
  return items;
}
