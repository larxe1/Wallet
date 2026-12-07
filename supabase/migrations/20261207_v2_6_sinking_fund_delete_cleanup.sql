-- WalletWatch v2.6 Migration
-- Atomic Sinking Fund Delete Cleanup RPC (transfers + direct/split income + fund row).
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor.
-- Strictly additive and idempotent (safe to re-run). Does NOT touch audiobook_* or archive.* tables.

CREATE OR REPLACE FUNCTION public.delete_sinking_fund_clean(
  p_fund_id uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_deleted_transfers int := 0;
  v_reverted_direct int := 0;
  v_reverted_split int := 0;
  v_income_row record;
  v_cleaned_splits jsonb;
  v_remaining_sum numeric;
  v_key text;
  v_raw_val text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF p_fund_id IS NULL THEN
    RAISE EXCEPTION 'Sinking fund ID is required';
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM public.sinking_funds
    WHERE id = p_fund_id
      AND user_id = v_uid
  ) THEN
    RAISE EXCEPTION 'Sinking fund not found';
  END IF;

  -- 1. Remove any inter-bucket transfers linked to this sinking fund
  DELETE FROM public.bucket_transfers
  WHERE user_id = v_uid
    AND (from_sinking_fund_id = p_fund_id OR to_sinking_fund_id = p_fund_id);
  GET DIAGNOSTICS v_deleted_transfers = ROW_COUNT;

  -- 2a. Revert direct sinking-fund income allocations back to 'exclude'
  UPDATE public.income
  SET budget_allocation = 'exclude',
      sinking_fund_id = NULL
  WHERE user_id = v_uid
    AND budget_allocation = 'sinking'
    AND sinking_fund_id = p_fund_id;
  GET DIAGNOSTICS v_reverted_direct = ROW_COUNT;

  -- 2b. Strip the deleted sinking fund from split income allocations (or revert to 'exclude' if empty)
  FOR v_income_row IN
    SELECT id, allocation_splits
    FROM public.income
    WHERE user_id = v_uid
      AND budget_allocation = 'split'
      AND (
        sinking_fund_id = p_fund_id
        OR (allocation_splits->>'sinking_fund_id') = p_fund_id::text
      )
    FOR UPDATE
  LOOP
    v_cleaned_splits :=
      COALESCE(v_income_row.allocation_splits, '{}'::jsonb) - 'sinking' - 'sinking_fund_id';
    v_remaining_sum := 0;

    FOREACH v_key IN ARRAY ARRAY['wants', 'grocery', 'utilities', 'emergency', 'next_month'] LOOP
      v_raw_val := NULLIF(trim(COALESCE(v_cleaned_splits->>v_key, '')), '');
      IF v_raw_val IS NOT NULL AND v_raw_val ~ '^[+-]?([0-9]+(\.[0-9]+)?|\.[0-9]+)$' THEN
        v_remaining_sum := v_remaining_sum + GREATEST(0::numeric, v_raw_val::numeric);
      END IF;
    END LOOP;

    IF v_remaining_sum <= 0 THEN
      UPDATE public.income
      SET budget_allocation = 'exclude',
          allocation_splits = NULL,
          sinking_fund_id = NULL
      WHERE id = v_income_row.id
        AND user_id = v_uid;
    ELSE
      UPDATE public.income
      SET allocation_splits = v_cleaned_splits,
          sinking_fund_id = NULL
      WHERE id = v_income_row.id
        AND user_id = v_uid;
    END IF;

    v_reverted_split := v_reverted_split + 1;
  END LOOP;

  -- 3. Delete the sinking fund itself
  DELETE FROM public.sinking_funds
  WHERE id = p_fund_id
    AND user_id = v_uid;

  RETURN jsonb_build_object(
    'deleted_transfers', v_deleted_transfers,
    'reverted_income', v_reverted_direct + v_reverted_split
  );
END;
$$;

REVOKE ALL ON FUNCTION public.delete_sinking_fund_clean(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_sinking_fund_clean(uuid) TO authenticated;
