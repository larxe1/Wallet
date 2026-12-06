-- WalletWatch v2.5 Migration
-- Credit Card Billing Cycles, Installment Plan Metadata, Idempotency Guards,
-- Atomic Category Merge RPC, Missing FK Indexes, and Security/RLS Hardening.
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor.
-- Strictly additive and idempotent (safe to re-run). Does NOT touch audiobook_* or archive.* tables.

-- =====================================================================
-- 1. Credit Card Billing Cycle columns on public.payment_methods
-- =====================================================================
ALTER TABLE public.payment_methods
  ADD COLUMN IF NOT EXISTS statement_cutoff_day int;

ALTER TABLE public.payment_methods
  ADD COLUMN IF NOT EXISTS due_days_after_cutoff int;

ALTER TABLE public.payment_methods
  ADD COLUMN IF NOT EXISTS payment_due_day int;

ALTER TABLE public.payment_methods
  ADD COLUMN IF NOT EXISTS statement_due_overrides jsonb NOT NULL DEFAULT '{}'::jsonb;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.payment_methods'::regclass
      AND conname = 'payment_methods_statement_cutoff_day_check'
  ) THEN
    ALTER TABLE public.payment_methods
      ADD CONSTRAINT payment_methods_statement_cutoff_day_check
      CHECK (statement_cutoff_day IS NULL OR (statement_cutoff_day BETWEEN 1 AND 31));
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.payment_methods'::regclass
      AND conname = 'payment_methods_due_days_after_cutoff_check'
  ) THEN
    ALTER TABLE public.payment_methods
      ADD CONSTRAINT payment_methods_due_days_after_cutoff_check
      CHECK (due_days_after_cutoff IS NULL OR (due_days_after_cutoff BETWEEN 1 AND 60));
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.payment_methods'::regclass
      AND conname = 'payment_methods_payment_due_day_check'
  ) THEN
    ALTER TABLE public.payment_methods
      ADD CONSTRAINT payment_methods_payment_due_day_check
      CHECK (payment_due_day IS NULL OR (payment_due_day BETWEEN 1 AND 31));
  END IF;
END $$;

-- Safely pre-seed RCBC credit card billing cycle defaults if unconfigured
UPDATE public.payment_methods
SET
  statement_cutoff_day = 8,
  due_days_after_cutoff = 25,
  statement_due_overrides = jsonb_build_object(
    '2026-09', jsonb_build_object('due_date', '2026-10-05', 'paid', true, 'estimated', false),
    '2026-10', jsonb_build_object('due_date', '2026-11-03', 'paid', true, 'estimated', false),
    '2026-11', jsonb_build_object('due_date', '2026-12-03', 'paid', true, 'estimated', false),
    '2026-12', jsonb_build_object('due_date', '2027-01-04', 'paid', false, 'estimated', true),
    '2027-01', jsonb_build_object('due_date', '2027-02-02', 'paid', false, 'estimated', true)
  ) || COALESCE(statement_due_overrides, '{}'::jsonb)
WHERE type = 'credit'
  AND lower(label) LIKE '%rcbc%'
  AND statement_cutoff_day IS NULL;

-- =====================================================================
-- 2. Installment metadata & idempotency columns on public.expenses & public.income
-- =====================================================================
ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS installment_group_id uuid;

ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS installment_index int;

ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS installment_total int;

ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS client_request_id uuid;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.expenses'::regclass
      AND conname = 'expenses_installment_index_check'
  ) THEN
    ALTER TABLE public.expenses
      ADD CONSTRAINT expenses_installment_index_check
      CHECK (installment_index IS NULL OR installment_index >= 1);
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.expenses'::regclass
      AND conname = 'expenses_installment_total_check'
  ) THEN
    ALTER TABLE public.expenses
      ADD CONSTRAINT expenses_installment_total_check
      CHECK (installment_total IS NULL OR installment_total >= 2);
  END IF;
END $$;

ALTER TABLE public.income
  ADD COLUMN IF NOT EXISTS client_request_id uuid;

-- =====================================================================
-- 3. Guarded partial unique indexes & installment group index
-- =====================================================================
DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1
    FROM public.expenses
    WHERE recurring_id IS NOT NULL
    GROUP BY user_id, recurring_id, expense_date
    HAVING count(*) > 1
  ) THEN
    CREATE UNIQUE INDEX IF NOT EXISTS uq_expenses_user_recurring_date
      ON public.expenses(user_id, recurring_id, expense_date)
      WHERE recurring_id IS NOT NULL;
  ELSE
    RAISE NOTICE 'Skipped uq_expenses_user_recurring_date: duplicate (user_id, recurring_id, expense_date) rows exist.';
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM public.income
    WHERE recurring_id IS NOT NULL
    GROUP BY user_id, recurring_id, income_date
    HAVING count(*) > 1
  ) THEN
    CREATE UNIQUE INDEX IF NOT EXISTS uq_income_user_recurring_date
      ON public.income(user_id, recurring_id, income_date)
      WHERE recurring_id IS NOT NULL;
  ELSE
    RAISE NOTICE 'Skipped uq_income_user_recurring_date: duplicate (user_id, recurring_id, income_date) rows exist.';
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM public.expenses
    WHERE client_request_id IS NOT NULL
    GROUP BY user_id, client_request_id
    HAVING count(*) > 1
  ) THEN
    CREATE UNIQUE INDEX IF NOT EXISTS uq_expenses_user_client_request
      ON public.expenses(user_id, client_request_id)
      WHERE client_request_id IS NOT NULL;
  ELSE
    RAISE NOTICE 'Skipped uq_expenses_user_client_request: duplicate (user_id, client_request_id) rows exist.';
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM public.income
    WHERE client_request_id IS NOT NULL
    GROUP BY user_id, client_request_id
    HAVING count(*) > 1
  ) THEN
    CREATE UNIQUE INDEX IF NOT EXISTS uq_income_user_client_request
      ON public.income(user_id, client_request_id)
      WHERE client_request_id IS NOT NULL;
  ELSE
    RAISE NOTICE 'Skipped uq_income_user_client_request: duplicate (user_id, client_request_id) rows exist.';
  END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_expenses_installment_group
  ON public.expenses(user_id, installment_group_id)
  WHERE installment_group_id IS NOT NULL;

-- =====================================================================
-- 4. Security Fixes: Lock down seed/trigger functions & harden RPCs
-- =====================================================================
REVOKE ALL ON FUNCTION public.seed_default_data(uuid) FROM PUBLIC, anon, authenticated;

CREATE OR REPLACE FUNCTION public.handle_new_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  PERFORM public.seed_default_data(new.id);
  RETURN new;
END;
$$;

REVOKE ALL ON FUNCTION public.handle_new_user() FROM PUBLIC, anon, authenticated;

-- a) get_monthly_spending (SECURITY INVOKER + fixed search_path + auth.uid() guard)
CREATE OR REPLACE FUNCTION public.get_monthly_spending(
  p_user_id uuid,
  p_year int,
  p_month int,
  p_wallet_id uuid DEFAULT NULL
)
RETURNS TABLE(
  category_name text,
  category_icon text,
  wallet_name text,
  wallet_id uuid,
  total_amount numeric
)
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL OR (p_user_id IS NOT NULL AND p_user_id <> v_uid) THEN
    RETURN;
  END IF;

  RETURN QUERY
  SELECT
    c.name AS category_name,
    c.icon AS category_icon,
    w.name AS wallet_name,
    w.id AS wallet_id,
    sum(e.amount) AS total_amount
  FROM public.expenses e
  LEFT JOIN public.categories c ON e.category_id = c.id
  LEFT JOIN public.wallets w ON e.wallet_id = w.id
  WHERE e.user_id = v_uid
    AND extract(year FROM e.expense_date) = p_year
    AND extract(month FROM e.expense_date) = p_month
    AND (p_wallet_id IS NULL OR e.wallet_id = p_wallet_id)
  GROUP BY c.name, c.icon, w.name, w.id
  ORDER BY total_amount DESC;
END;
$$;

REVOKE ALL ON FUNCTION public.get_monthly_spending(uuid, int, int, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_monthly_spending(uuid, int, int, uuid) TO authenticated;

-- b) get_3month_avg (SECURITY INVOKER + fixed search_path + auth.uid() guard)
CREATE OR REPLACE FUNCTION public.get_3month_avg(
  p_user_id uuid,
  p_year int,
  p_month int
)
RETURNS TABLE(
  category_name text,
  wallet_name text,
  avg_amount numeric
)
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  target_date date := make_date(p_year, p_month, 1);
  start_date date := target_date - interval '2 months';
  end_date date := (target_date + interval '1 month') - interval '1 day';
BEGIN
  IF v_uid IS NULL OR (p_user_id IS NOT NULL AND p_user_id <> v_uid) THEN
    RETURN;
  END IF;

  RETURN QUERY
  SELECT
    c.name AS category_name,
    w.name AS wallet_name,
    sum(e.amount) / 3.0 AS avg_amount
  FROM public.expenses e
  LEFT JOIN public.categories c ON e.category_id = c.id
  LEFT JOIN public.wallets w ON e.wallet_id = w.id
  WHERE e.user_id = v_uid
    AND e.expense_date >= start_date
    AND e.expense_date <= end_date
  GROUP BY c.name, w.name;
END;
$$;

REVOKE ALL ON FUNCTION public.get_3month_avg(uuid, int, int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_3month_avg(uuid, int, int) TO authenticated;

-- c) get_wallet_balances (SECURITY INVOKER + fixed search_path + auth.uid() guard)
CREATE OR REPLACE FUNCTION public.get_wallet_balances(
  p_user_id uuid,
  p_year int,
  p_month int
)
RETURNS TABLE(
  wallet_id uuid,
  wallet_name text,
  wallet_color text,
  total_income numeric,
  total_expenses numeric,
  balance numeric
)
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL OR (p_user_id IS NOT NULL AND p_user_id <> v_uid) THEN
    RETURN;
  END IF;

  RETURN QUERY
  WITH inc AS (
    SELECT i.wallet_id, sum(i.amount) AS amt
    FROM public.income i
    WHERE i.user_id = v_uid
      AND extract(year FROM i.income_date) = p_year
      AND extract(month FROM i.income_date) = p_month
    GROUP BY i.wallet_id
  ),
  exp AS (
    SELECT e.wallet_id, sum(e.amount) AS amt
    FROM public.expenses e
    WHERE e.user_id = v_uid
      AND extract(year FROM e.expense_date) = p_year
      AND extract(month FROM e.expense_date) = p_month
    GROUP BY e.wallet_id
  )
  SELECT
    w.id AS wallet_id,
    w.name AS wallet_name,
    w.color AS wallet_color,
    coalesce(inc.amt, 0) AS total_income,
    coalesce(exp.amt, 0) AS total_expenses,
    (coalesce(inc.amt, 0) - coalesce(exp.amt, 0)) AS balance
  FROM public.wallets w
  LEFT JOIN inc ON w.id = inc.wallet_id
  LEFT JOIN exp ON w.id = exp.wallet_id
  WHERE w.user_id = v_uid;
END;
$$;

REVOKE ALL ON FUNCTION public.get_wallet_balances(uuid, int, int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_wallet_balances(uuid, int, int) TO authenticated;

-- d) get_annual_summary (SECURITY INVOKER + fixed search_path + auth.uid() guard)
CREATE OR REPLACE FUNCTION public.get_annual_summary(
  p_user_id uuid,
  p_year int
)
RETURNS TABLE(
  month_num int,
  total_expenses numeric,
  total_income numeric
)
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL OR (p_user_id IS NOT NULL AND p_user_id <> v_uid) THEN
    RETURN;
  END IF;

  RETURN QUERY
  WITH months AS (
    SELECT generate_series(1, 12) AS m
  ),
  inc AS (
    SELECT extract(month FROM i.income_date)::int AS m, sum(i.amount) AS amt
    FROM public.income i
    WHERE i.user_id = v_uid AND extract(year FROM i.income_date) = p_year
    GROUP BY extract(month FROM i.income_date)::int
  ),
  exp AS (
    SELECT extract(month FROM e.expense_date)::int AS m, sum(e.amount) AS amt
    FROM public.expenses e
    WHERE e.user_id = v_uid AND extract(year FROM e.expense_date) = p_year
    GROUP BY extract(month FROM e.expense_date)::int
  )
  SELECT
    m.m AS month_num,
    coalesce(exp.amt, 0) AS total_expenses,
    coalesce(inc.amt, 0) AS total_income
  FROM months m
  LEFT JOIN inc ON m.m = inc.m
  LEFT JOIN exp ON m.m = exp.m
  ORDER BY m.m;
END;
$$;

REVOKE ALL ON FUNCTION public.get_annual_summary(uuid, int) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_annual_summary(uuid, int) TO authenticated;

-- =====================================================================
-- 5. Atomic Category Merge RPC
-- =====================================================================
CREATE OR REPLACE FUNCTION public.merge_categories(
  p_source_id uuid,
  p_target_id uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_moved_expenses int := 0;
  v_moved_recurring int := 0;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required';
  END IF;

  IF p_source_id IS NULL OR p_target_id IS NULL THEN
    RAISE EXCEPTION 'Source and target category IDs are required';
  END IF;

  IF p_source_id = p_target_id THEN
    RAISE EXCEPTION 'Cannot merge a category into itself';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.categories
    WHERE id = p_source_id AND user_id = v_uid
  ) THEN
    RAISE EXCEPTION 'Source category not found';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.categories
    WHERE id = p_target_id AND user_id = v_uid
  ) THEN
    RAISE EXCEPTION 'Target category not found';
  END IF;

  UPDATE public.expenses
  SET category_id = p_target_id
  WHERE user_id = v_uid
    AND category_id = p_source_id;
  GET DIAGNOSTICS v_moved_expenses = ROW_COUNT;

  UPDATE public.recurring_transactions
  SET category_id = p_target_id
  WHERE user_id = v_uid
    AND category_id = p_source_id;
  GET DIAGNOSTICS v_moved_recurring = ROW_COUNT;

  DELETE FROM public.categories
  WHERE id = p_source_id
    AND user_id = v_uid;

  RETURN jsonb_build_object(
    'moved_expenses', v_moved_expenses,
    'moved_recurring', v_moved_recurring
  );
END;
$$;

REVOKE ALL ON FUNCTION public.merge_categories(uuid, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.merge_categories(uuid, uuid) TO authenticated;

-- =====================================================================
-- 6. Missing FK Indexes on Money Tracker tables
-- =====================================================================
CREATE INDEX IF NOT EXISTS idx_bucket_transfers_from_sinking_fund_id
  ON public.bucket_transfers(from_sinking_fund_id);

CREATE INDEX IF NOT EXISTS idx_bucket_transfers_to_sinking_fund_id
  ON public.bucket_transfers(to_sinking_fund_id);

CREATE INDEX IF NOT EXISTS idx_categories_user_id
  ON public.categories(user_id);

CREATE INDEX IF NOT EXISTS idx_expenses_payment_method_id
  ON public.expenses(payment_method_id);

CREATE INDEX IF NOT EXISTS idx_income_sinking_fund_id
  ON public.income(sinking_fund_id);

CREATE INDEX IF NOT EXISTS idx_payment_methods_user_id
  ON public.payment_methods(user_id);

CREATE INDEX IF NOT EXISTS idx_recurring_transactions_category_id
  ON public.recurring_transactions(category_id);

CREATE INDEX IF NOT EXISTS idx_recurring_transactions_payment_method_id
  ON public.recurring_transactions(payment_method_id);

CREATE INDEX IF NOT EXISTS idx_recurring_transactions_wallet_id
  ON public.recurring_transactions(wallet_id);

CREATE INDEX IF NOT EXISTS idx_variable_bill_months_recurring_id
  ON public.variable_bill_months(recurring_id);

-- =====================================================================
-- 7. Optimize RLS policies on Money Tracker tables with (select auth.uid())
--    Strictly scoped to the 10 Money Tracker tables (never touches audiobook_* or archive.*)
-- =====================================================================
DO $$
DECLARE
  t text;
  p record;
  mt_tables text[] := ARRAY[
    'wallets',
    'categories',
    'payment_methods',
    'recurring_transactions',
    'expenses',
    'income',
    'budget_settings',
    'sinking_funds',
    'variable_bill_months',
    'bucket_transfers'
  ];
BEGIN
  FOREACH t IN ARRAY mt_tables LOOP
    IF to_regclass(format('public.%I', t)) IS NULL THEN
      CONTINUE;
    END IF;

    EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', t);

    FOR p IN
      SELECT policyname
      FROM pg_policies
      WHERE schemaname = 'public'
        AND tablename = t
    LOOP
      EXECUTE format('DROP POLICY IF EXISTS %I ON public.%I', p.policyname, t);
    END LOOP;

    EXECUTE format(
      'CREATE POLICY %I ON public.%I FOR SELECT USING ((select auth.uid()) = user_id)',
      format('Users can view their own %s', t), t
    );

    EXECUTE format(
      'CREATE POLICY %I ON public.%I FOR INSERT WITH CHECK ((select auth.uid()) = user_id)',
      format('Users can insert their own %s', t), t
    );

    EXECUTE format(
      'CREATE POLICY %I ON public.%I FOR UPDATE USING ((select auth.uid()) = user_id) WITH CHECK ((select auth.uid()) = user_id)',
      format('Users can update their own %s', t), t
    );

    EXECUTE format(
      'CREATE POLICY %I ON public.%I FOR DELETE USING ((select auth.uid()) = user_id)',
      format('Users can delete their own %s', t), t
    );
  END LOOP;
END $$;
