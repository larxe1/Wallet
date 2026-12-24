import { supabase } from '../lib/supabase.js';
import { planBackupRestore } from './dataSafetyExport.js';
import { fetchAllPages } from './supabasePagination.js';
import { isSchemaMissingError } from './budgetMath.js';

const RESTORE_CHUNK_SIZE = 100;

const CONFLICT_KEYS = {
  budget_settings: 'user_id',
  category_keyword_stats: 'user_id,keyword_type,keyword,category_id',
};

const TABLES_WITHOUT_ID = new Set(['budget_settings', 'category_keyword_stats']);

function chunkArray(items, size = RESTORE_CHUNK_SIZE) {
  const out = [];
  for (let i = 0; i < items.length; i += size) {
    out.push(items.slice(i, i + size));
  }
  return out;
}

async function fetchExistingIdsForTable(table, userId) {
  if (TABLES_WITHOUT_ID.has(table)) {
    return { table, ids: [], schemaMissing: false, error: null };
  }
  const res = await fetchAllPages(() =>
    supabase
      .from(table)
      .select('id')
      .eq('user_id', userId)
      .order('id', { ascending: true }),
  );
  if (res.error) {
    if (isSchemaMissingError(res.error)) {
      return { table, ids: [], schemaMissing: true, error: null };
    }
    return { table, ids: [], schemaMissing: false, error: res.error.message || `Failed reading ${table}.` };
  }
  return {
    table,
    ids: (res.data || []).map((row) => row?.id).filter(Boolean),
    schemaMissing: false,
    error: null,
  };
}

/**
 * Executes an FK-ordered backup restore against Supabase in merge or replace mode.
 *
 * @param {{ parsedBackup: object, mode?: 'merge' | 'replace', userId: string, onProgress?: (p: { table: string, step: number, total: number, inserted: number }) => void }} options
 * @returns {Promise<{ ok: boolean, insertedCounts: Record<string, number>, skippedCounts: Record<string, number>, errors: string[] }>}
 */
export async function executeBackupRestore({
  parsedBackup,
  mode = 'merge',
  userId,
  onProgress,
} = {}) {
  const normalizedMode = mode === 'replace' ? 'replace' : 'merge';
  const insertedCounts = {};
  const skippedCounts = {};
  const errors = [];

  if (!parsedBackup || typeof parsedBackup !== 'object') {
    return {
      ok: false,
      insertedCounts,
      skippedCounts,
      errors: ['Parsed backup payload is required.'],
    };
  }
  if (!userId) {
    return {
      ok: false,
      insertedCounts,
      skippedCounts,
      errors: ['User ID is required to restore a backup.'],
    };
  }

  let existingIdsByTable = {};
  const missingTables = new Set();

  if (normalizedMode === 'merge') {
    const dryPlan = planBackupRestore({
      parsedBackup,
      existingIdsByTable: {},
      mode: 'merge',
      userId,
    });
    const fetchTables = (dryPlan.insertOrder || []).filter(
      (table) => !TABLES_WITHOUT_ID.has(table),
    );
    const idResults = await Promise.all(
      fetchTables.map((table) => fetchExistingIdsForTable(table, userId)),
    );
    for (const r of idResults) {
      if (r.schemaMissing) {
        missingTables.add(r.table);
        continue;
      }
      if (r.error) {
        errors.push(`[${r.table}] ${r.error}`);
        continue;
      }
      existingIdsByTable[r.table] = r.ids;
    }

    if (errors.length > 0) {
      return {
        ok: false,
        insertedCounts,
        skippedCounts,
        errors,
      };
    }
  }

  const plan = planBackupRestore({
    parsedBackup,
    existingIdsByTable,
    mode: normalizedMode,
    userId,
  });

  const insertOrder = plan.insertOrder || [];
  const deleteOrder = plan.deleteOrder || [];

  for (const table of insertOrder) {
    insertedCounts[table] = 0;
    skippedCounts[table] = Number(plan.tables?.[table]?.skippedCount || 0);
  }

  if (normalizedMode === 'replace') {
    for (const table of deleteOrder) {
      const { error: delErr } = await supabase
        .from(table)
        .delete()
        .eq('user_id', userId);

      if (delErr) {
        if (isSchemaMissingError(delErr)) {
          missingTables.add(table);
          continue;
        }
        errors.push(`[delete:${table}] ${delErr.message || 'Delete failed.'}`);
        return {
          ok: false,
          insertedCounts,
          skippedCounts,
          errors,
        };
      }
    }
  }

  const totalSteps = insertOrder.length;
  for (let i = 0; i < totalSteps; i += 1) {
    const table = insertOrder[i];
    const tablePlan = plan.tables?.[table] || { toInsert: [], skippedCount: 0 };
    const rows = Array.isArray(tablePlan.toInsert) ? tablePlan.toInsert : [];

    if (rows.length === 0 || missingTables.has(table)) {
      if (missingTables.has(table) && rows.length > 0) {
        skippedCounts[table] += rows.length;
      }
      onProgress?.({ table, step: i + 1, total: totalSteps, inserted: insertedCounts[table] });
      continue;
    }

    const conflictKey = CONFLICT_KEYS[table] || 'id';
    const chunks = chunkArray(rows, RESTORE_CHUNK_SIZE);

    for (const chunk of chunks) {
      const { error: upsertErr } = await supabase
        .from(table)
        .upsert(chunk, { onConflict: conflictKey });

      if (upsertErr) {
        if (isSchemaMissingError(upsertErr)) {
          missingTables.add(table);
          skippedCounts[table] += chunk.length;
          errors.push(`[insert:${table}] Table is missing; run the latest Supabase migration first.`);
          break;
        }
        errors.push(`[insert:${table}] ${upsertErr.message || 'Upsert failed.'}`);
        continue;
      }
      insertedCounts[table] += chunk.length;
    }

    onProgress?.({ table, step: i + 1, total: totalSteps, inserted: insertedCounts[table] });
  }

  return {
    ok: errors.length === 0,
    insertedCounts,
    skippedCounts,
    errors,
  };
}
