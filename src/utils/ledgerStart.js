// The ledger starts in December 2026. Earlier months are archived and are
// not navigable anywhere in the app.
export const LEDGER_START_YEAR = 2026;
export const LEDGER_START_MONTH = 11; // 0-based (December)

/**
 * Clamp a 0-based month/year pair so it is never earlier than the ledger start.
 * @param {number} month 0-based month
 * @param {number} year full year
 * @returns {{ month: number, year: number }}
 */
export const clampToLedgerStart = (month, year) => {
  if (
    year < LEDGER_START_YEAR ||
    (year === LEDGER_START_YEAR && month < LEDGER_START_MONTH)
  ) {
    return { month: LEDGER_START_MONTH, year: LEDGER_START_YEAR };
  }
  return { month, year };
};

/**
 * The app runs in single-wallet mode: every transaction belongs to the first
 * wallet by sort_order. Returns null when no wallet is available yet.
 * @param {Array<{ id: string, sort_order?: number }>} wallets
 * @returns {string | null}
 */
export const getPrimaryWalletId = (wallets) => {
  if (!Array.isArray(wallets) || wallets.length === 0) return null;
  const sorted = [...wallets].sort((a, b) => {
    const ao = Number.isFinite(Number(a?.sort_order)) ? Number(a.sort_order) : Number.POSITIVE_INFINITY;
    const bo = Number.isFinite(Number(b?.sort_order)) ? Number(b.sort_order) : Number.POSITIVE_INFINITY;
    return ao - bo;
  });
  return sorted[0]?.id ?? wallets[0]?.id ?? null;
};
