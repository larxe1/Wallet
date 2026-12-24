import { supabase } from '../lib/supabase.js';

export const RECEIPTS_BUCKET = 'receipts';
export const MAX_RECEIPT_BYTES = 5 * 1024 * 1024;
export const ALLOWED_RECEIPT_MIME = [
  'image/jpeg',
  'image/png',
  'image/webp',
  'image/heic',
  'image/heif',
];

const MIME_TO_EXT = {
  'image/jpeg': 'jpg',
  'image/png': 'png',
  'image/webp': 'webp',
  'image/heic': 'heic',
  'image/heif': 'heif',
};

function sanitizeSegment(value, fallback = 'item') {
  const cleaned = String(value ?? '')
    .trim()
    .replace(/[^a-zA-Z0-9_-]/g, '');
  return cleaned || fallback;
}

/**
 * Uploads a receipt image to the private `receipts` Supabase Storage bucket.
 *
 * @param {File | Blob} file
 * @param {{ userId: string, kind: string, recordId: string }} options
 * @returns {Promise<{ path: string | null, error: string | null }>}
 */
export async function uploadReceipt(file, { userId, kind, recordId } = {}) {
  if (!file) {
    return { path: null, error: 'Receipt file is required.' };
  }
  if (!userId) {
    return { path: null, error: 'User ID is required to upload a receipt.' };
  }
  if (!kind || !recordId) {
    return { path: null, error: 'Receipt kind and record ID are required.' };
  }

  const size = Number(file.size || 0);
  if (!Number.isFinite(size) || size <= 0) {
    return { path: null, error: 'Receipt file is empty.' };
  }
  if (size > MAX_RECEIPT_BYTES) {
    return { path: null, error: 'Receipt image must be 5 MB or smaller.' };
  }

  const mime = String(file.type || '').trim().toLowerCase();
  if (!ALLOWED_RECEIPT_MIME.includes(mime)) {
    return {
      path: null,
      error: 'Unsupported receipt format. Use JPEG, PNG, WebP, HEIC, or HEIF.',
    };
  }

  const ext = MIME_TO_EXT[mime] || 'jpg';
  const safeUser = sanitizeSegment(userId, '');
  if (!safeUser) {
    return { path: null, error: 'Invalid user ID for receipt upload.' };
  }
  const safeKind = sanitizeSegment(kind, 'expense');
  const safeRecordId = sanitizeSegment(recordId, 'record');
  const path = `${safeUser}/${safeKind}/${safeRecordId}-${Date.now()}.${ext}`;

  try {
    const { data, error } = await supabase.storage
      .from(RECEIPTS_BUCKET)
      .upload(path, file, {
        upsert: true,
        contentType: mime,
      });

    if (error) {
      return { path: null, error: error.message || 'Failed to upload receipt.' };
    }
    return { path: data?.path || path, error: null };
  } catch (err) {
    return { path: null, error: err?.message || 'Failed to upload receipt.' };
  }
}

/**
 * Generates a short-lived signed URL for viewing a private receipt object.
 *
 * @param {string} path
 * @param {number} [expiresInSec=3600]
 * @returns {Promise<{ url: string | null, error: string | null }>}
 */
export async function getReceiptSignedUrl(path, expiresInSec = 3600) {
  const cleanPath = String(path || '').trim();
  if (!cleanPath) {
    return { url: null, error: 'Receipt path is required.' };
  }
  const ttl = Number.isFinite(Number(expiresInSec)) && Number(expiresInSec) > 0
    ? Math.floor(Number(expiresInSec))
    : 3600;

  try {
    const { data, error } = await supabase.storage
      .from(RECEIPTS_BUCKET)
      .createSignedUrl(cleanPath, ttl);

    if (error) {
      return { url: null, error: error.message || 'Failed to load receipt URL.' };
    }
    return { url: data?.signedUrl || null, error: null };
  } catch (err) {
    return { url: null, error: err?.message || 'Failed to load receipt URL.' };
  }
}

/**
 * Deletes a receipt object from the private `receipts` bucket.
 *
 * @param {string} path
 * @returns {Promise<{ error: string | null }>}
 */
export async function deleteReceipt(path) {
  const cleanPath = String(path || '').trim();
  if (!cleanPath) {
    return { error: null };
  }

  try {
    const { error } = await supabase.storage
      .from(RECEIPTS_BUCKET)
      .remove([cleanPath]);

    if (error) {
      return { error: error.message || 'Failed to delete receipt.' };
    }
    return { error: null };
  } catch (err) {
    return { error: err?.message || 'Failed to delete receipt.' };
  }
}
