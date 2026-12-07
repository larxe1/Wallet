-- WalletWatch v2.7 Migration
-- Recurring end_date, Sinking Fund start_date, Spend from Sinking Fund (expenses.sinking_fund_id),
-- updated delete_sinking_fund_clean RPC, and pg_cron background recurring auto-post function.
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor.
-- Strictly additive and idempotent (safe to re-run). Does NOT touch audiobook_* or archive.* tables.

-- =====================================================================
-- 1. Schema extensions (recurring_transactions.end_date, sinking_funds.start_date, expenses.sinking_fund_id)
-- =====================================================================
ALTER TABLE public.recurring_transactions
  ADD COLUMN IF NOT EXISTS end_date date;

ALTER TABLE public.sinking_funds
  ADD COLUMN IF NOT EXISTS start_date date;

ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS sinking_fund_id uuid REFERENCES public.sinking_funds(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_expenses_sinking_fund_id
  ON public.expenses(sinking_fund_id);

-- =====================================================================
-- 2. Update public.delete_sinking_fund_clean to also clear expenses.sinking_fund_id
-- =====================================================================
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
  v_cleared_expenses int := 0;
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

  -- 3. Clear sinking_fund_id on any expenses paid from this fund
  UPDATE public.expenses
  SET sinking_fund_id = NULL
  WHERE user_id = v_uid
    AND sinking_fund_id = p_fund_id;
  GET DIAGNOSTICS v_cleared_expenses = ROW_COUNT;

  -- 4. Delete the sinking fund itself
  DELETE FROM public.sinking_funds
  WHERE id = p_fund_id
    AND user_id = v_uid;

  RETURN jsonb_build_object(
    'deleted_transfers', v_deleted_transfers,
    'reverted_income', v_reverted_direct + v_reverted_split,
    'cleared_expenses', v_cleared_expenses
  );
END;
$$;

REVOKE ALL ON FUNCTION public.delete_sinking_fund_clean(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_sinking_fund_clean(uuid) TO authenticated;

-- =====================================================================
-- 3. Background recurring auto-post function (Asia/Manila daily schedule)
-- =====================================================================
CREATE OR REPLACE FUNCTION public.process_due_recurring_transactions()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_today date := (now() AT TIME ZONE 'Asia/Manila')::date;
  v_month_start date := date_trunc('month', v_today)::date;
  v_month_end date := (v_month_start + interval '1 month - 1 day')::date;
  v_max_day int := extract(day from v_month_end)::int;
  v_today_year int := extract(year from v_today)::int;
  v_today_month int := extract(month from v_today)::int;
  v_rule record;
  v_freq text;
  v_is_income boolean;
  v_end_of_month boolean;
  v_step_months int;
  v_months_diff int;
  v_desired_day int;
  v_clamped_day int;
  v_due_date date;
  v_already_exists boolean;
  v_cursor date;
  v_max_due date;
  v_last_posted_to_record date;
  v_safety int;
  v_posted int := 0;
  v_skipped int := 0;
BEGIN
  FOR v_rule IN
    SELECT *
    FROM public.recurring_transactions
    WHERE is_active = true
  LOOP
    v_freq := lower(coalesce(v_rule.frequency_type, 'monthly'));
    IF v_freq = 'flexible_monthly' OR coalesce(v_rule.is_variable_bill, false) = true THEN
      v_skipped := v_skipped + 1;
      CONTINUE;
    END IF;

    v_is_income := (lower(coalesce(v_rule.type, 'expense')) = 'income');
    v_end_of_month := coalesce(v_rule.end_of_month, false);

    IF v_freq IN ('monthly', 'semi_annual', 'annual') THEN
      IF v_rule.last_posted_date IS NOT NULL
         AND extract(year from v_rule.last_posted_date)::int = v_today_year
         AND extract(month from v_rule.last_posted_date)::int = v_today_month THEN
        v_skipped := v_skipped + 1;
        CONTINUE;
      END IF;

      IF v_freq IN ('semi_annual', 'annual') THEN
        IF v_rule.start_date IS NULL THEN
          v_skipped := v_skipped + 1;
          CONTINUE;
        END IF;
        v_step_months := CASE WHEN v_freq = 'semi_annual' THEN 6 ELSE 12 END;
        v_months_diff :=
          (v_today_year - extract(year from v_rule.start_date)::int) * 12 +
          (v_today_month - extract(month from v_rule.start_date)::int);
        IF v_months_diff < 0 OR (v_months_diff % v_step_months) <> 0 THEN
          v_skipped := v_skipped + 1;
          CONTINUE;
        END IF;
        v_desired_day := GREATEST(1, coalesce(v_rule.day_of_month, extract(day from v_rule.start_date)::int));
      ELSE
        v_desired_day := GREATEST(1, coalesce(v_rule.day_of_month, 1));
      END IF;

      v_clamped_day := CASE WHEN v_end_of_month THEN v_max_day ELSE LEAST(v_desired_day, v_max_day) END;
      v_due_date := make_date(v_today_year, v_today_month, v_clamped_day);

      IF v_rule.start_date IS NOT NULL AND v_due_date < v_rule.start_date THEN
        v_skipped := v_skipped + 1;
        CONTINUE;
      END IF;

      IF v_rule.end_date IS NOT NULL AND v_due_date > v_rule.end_date THEN
        v_skipped := v_skipped + 1;
        CONTINUE;
      END IF;

      IF v_due_date > v_today THEN
        v_skipped := v_skipped + 1;
        CONTINUE;
      END IF;

      IF v_is_income THEN
        SELECT EXISTS (
          SELECT 1
          FROM public.income i
          WHERE i.user_id = v_rule.user_id
            AND i.recurring_id = v_rule.id
            AND i.income_date >= v_month_start
            AND i.income_date <= v_month_end
        ) INTO v_already_exists;
      ELSE
        SELECT EXISTS (
          SELECT 1
          FROM public.expenses e
          WHERE e.user_id = v_rule.user_id
            AND e.recurring_id = v_rule.id
            AND e.expense_date >= v_month_start
            AND e.expense_date <= v_month_end
        ) INTO v_already_exists;
      END IF;

      IF v_already_exists THEN
        UPDATE public.recurring_transactions
        SET last_posted_date = v_due_date
        WHERE id = v_rule.id;
        v_skipped := v_skipped + 1;
        CONTINUE;
      END IF;

      BEGIN
        IF v_is_income THEN
          INSERT INTO public.income (
            user_id,
            wallet_id,
            amount,
            description,
            income_date,
            recurring_id,
            budget_allocation
          ) VALUES (
            v_rule.user_id,
            v_rule.wallet_id,
            v_rule.amount,
            coalesce(nullif(trim(v_rule.description), ''), 'Recurring Income'),
            v_due_date,
            v_rule.id,
            'budget'
          );
        ELSE
          INSERT INTO public.expenses (
            user_id,
            wallet_id,
            category_id,
            payment_method_id,
            amount,
            description,
            expense_date,
            is_recurring,
            recurring_id,
            expense_class
          ) VALUES (
            v_rule.user_id,
            v_rule.wallet_id,
            v_rule.category_id,
            v_rule.payment_method_id,
            v_rule.amount,
            coalesce(nullif(trim(v_rule.description), ''), 'Recurring Expense'),
            v_due_date,
            true,
            v_rule.id,
            coalesce(nullif(trim(v_rule.expense_class), ''), 'essential')
          );
        END IF;

        v_posted := v_posted + 1;
      EXCEPTION
        WHEN unique_violation THEN
          v_skipped := v_skipped + 1;
      END;

      UPDATE public.recurring_transactions
      SET last_posted_date = v_due_date
      WHERE id = v_rule.id;

    ELSIF v_freq = 'interval' THEN
      IF v_rule.start_date IS NULL OR coalesce(v_rule.interval_days, 0) <= 0 THEN
        v_skipped := v_skipped + 1;
        CONTINUE;
      END IF;

      v_cursor := CASE
        WHEN v_rule.last_posted_date IS NOT NULL THEN (v_rule.last_posted_date + v_rule.interval_days)
        ELSE v_rule.start_date
      END;
      v_max_due := CASE
        WHEN v_rule.end_date IS NOT NULL AND v_rule.end_date < v_today THEN v_rule.end_date
        ELSE v_today
      END;
      v_last_posted_to_record := NULL;
      v_safety := 0;

      WHILE v_cursor <= v_max_due AND v_safety < 500 LOOP
        IF v_cursor >= v_rule.start_date THEN
          IF v_is_income THEN
            SELECT EXISTS (
              SELECT 1
              FROM public.income i
              WHERE i.user_id = v_rule.user_id
                AND i.recurring_id = v_rule.id
                AND i.income_date = v_cursor
            ) INTO v_already_exists;
          ELSE
            SELECT EXISTS (
              SELECT 1
              FROM public.expenses e
              WHERE e.user_id = v_rule.user_id
                AND e.recurring_id = v_rule.id
                AND e.expense_date = v_cursor
            ) INTO v_already_exists;
          END IF;

          IF v_already_exists THEN
            v_skipped := v_skipped + 1;
          ELSE
            BEGIN
              IF v_is_income THEN
                INSERT INTO public.income (
                  user_id,
                  wallet_id,
                  amount,
                  description,
                  income_date,
                  recurring_id,
                  budget_allocation
                ) VALUES (
                  v_rule.user_id,
                  v_rule.wallet_id,
                  v_rule.amount,
                  coalesce(nullif(trim(v_rule.description), ''), 'Recurring Income'),
                  v_cursor,
                  v_rule.id,
                  'budget'
                );
              ELSE
                INSERT INTO public.expenses (
                  user_id,
                  wallet_id,
                  category_id,
                  payment_method_id,
                  amount,
                  description,
                  expense_date,
                  is_recurring,
                  recurring_id,
                  expense_class
                ) VALUES (
                  v_rule.user_id,
                  v_rule.wallet_id,
                  v_rule.category_id,
                  v_rule.payment_method_id,
                  v_rule.amount,
                  coalesce(nullif(trim(v_rule.description), ''), 'Recurring Expense'),
                  v_cursor,
                  true,
                  v_rule.id,
                  coalesce(nullif(trim(v_rule.expense_class), ''), 'essential')
                );
              END IF;

              v_posted := v_posted + 1;
            EXCEPTION
              WHEN unique_violation THEN
                v_skipped := v_skipped + 1;
            END;
          END IF;

          v_last_posted_to_record := v_cursor;
        END IF;

        v_cursor := v_cursor + v_rule.interval_days;
        v_safety := v_safety + 1;
      END LOOP;

      IF v_last_posted_to_record IS NOT NULL THEN
        UPDATE public.recurring_transactions
        SET last_posted_date = v_last_posted_to_record
        WHERE id = v_rule.id;
      END IF;
    ELSE
      v_skipped := v_skipped + 1;
    END IF;
  END LOOP;

  RETURN jsonb_build_object(
    'date', v_today,
    'posted', v_posted,
    'skipped', v_skipped
  );
END;
$$;

REVOKE ALL ON FUNCTION public.process_due_recurring_transactions() FROM PUBLIC, anon, authenticated;

-- =====================================================================
-- 4. Idempotent pg_cron schedule (daily at 00:05 Asia/Manila = 16:05 UTC)
-- =====================================================================
DO $$
BEGIN
  CREATE EXTENSION IF NOT EXISTS pg_cron;
EXCEPTION
  WHEN insufficient_privilege THEN
    RAISE NOTICE 'pg_cron extension creation skipped';
END $$;

DO $$
DECLARE
  v_job_id bigint;
BEGIN
  IF to_regclass('cron.job') IS NOT NULL THEN
    FOR v_job_id IN
      SELECT jobid
      FROM cron.job
      WHERE jobname = 'wallet-watch-daily-recurring-autopost'
    LOOP
      PERFORM cron.unschedule(v_job_id);
    END LOOP;

    PERFORM cron.schedule(
      'wallet-watch-daily-recurring-autopost',
      '5 16 * * *',
      'SELECT public.process_due_recurring_transactions();'
    );
  END IF;
END $$;
