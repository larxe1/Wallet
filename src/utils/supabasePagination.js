/**
 * Fetches all rows across Supabase PostgREST page boundaries using `.range(from, to)`
 * until a page returns fewer than `pageSize` rows.
 *
 * Callers MUST include a deterministic `.order('id', { ascending: true })` tiebreaker
 * inside `buildQuery` so rows cannot shift or duplicate across page fetches.
 *
 * @param {() => any} buildQuery Factory returning a fresh Supabase query builder (or PromiseLike when invoked with `(from, to)`).
 * @param {number} [pageSize=1000] Number of rows per page (default 1000, PostgREST default max).
 * @returns {Promise<{ data: any[] | null, error: any }>}
 */
export async function fetchAllPages(buildQuery, pageSize = 1000) {
  if (typeof buildQuery !== 'function') {
    throw new TypeError('fetchAllPages requires a buildQuery function');
  }

  const safePageSize = Math.max(1, Math.floor(Number(pageSize) || 1000));
  const allRows = [];
  let from = 0;

  while (true) {
    const to = from + safePageSize - 1;
    const queryOrPromise = buildQuery(from, to);
    const result =
      queryOrPromise && typeof queryOrPromise.range === 'function'
        ? await queryOrPromise.range(from, to)
        : await queryOrPromise;

    if (result?.error) {
      return { data: null, error: result.error };
    }

    const batch = Array.isArray(result?.data) ? result.data : [];
    allRows.push(...batch);

    if (batch.length < safePageSize) {
      break;
    }

    from += safePageSize;
  }

  return { data: allRows, error: null };
}
