-- WalletWatch v2.8 Migration
-- Debt Tracker (debts, debt_payments), Early Recurring Pay (recurring_occurrence_date + updated autopost RPC),
-- and Smart Categories (auto_sort_categories, category_keyword_stats, backfill, and RPCs).
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor.
-- Strictly additive and idempotent (safe to re-run). Does NOT touch audiobook_* or archive.* tables.

-- =====================================================================
-- 1. Debt Tracker: public.debts & public.debt_payments
-- =====================================================================
CREATE TABLE IF NOT EXISTS public.debts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  borrower_name text NOT NULL,
  amount numeric(12, 2) NOT NULL CHECK (amount > 0),
  paid_amount numeric(12, 2) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0),
  description text,
  lent_date date NOT NULL DEFAULT CURRENT_DATE,
  due_date date,
  status text NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'partial', 'paid')),
  default_track_as_income boolean NOT NULL DEFAULT false,
  default_income_allocation text NOT NULL DEFAULT 'exclude' CHECK (
    default_income_allocation IN (
      'exclude',
      'budget',
      'wants',
      'emergency',
      'sinking',
      'split',
      'grocery',
      'utilities',
      'next_month'
    )
  ),
  settled_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_debts_user_status
  ON public.debts(user_id, status);

ALTER TABLE public.debts ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view their own debts" ON public.debts;
CREATE POLICY "Users can view their own debts"
  ON public.debts FOR SELECT
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can insert their own debts" ON public.debts;
CREATE POLICY "Users can insert their own debts"
  ON public.debts FOR INSERT
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can update their own debts" ON public.debts;
CREATE POLICY "Users can update their own debts"
  ON public.debts FOR UPDATE
  USING ((SELECT auth.uid()) = user_id)
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can delete their own debts" ON public.debts;
CREATE POLICY "Users can delete their own debts"
  ON public.debts FOR DELETE
  USING ((SELECT auth.uid()) = user_id);

CREATE TABLE IF NOT EXISTS public.debt_payments (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  debt_id uuid NOT NULL REFERENCES public.debts(id) ON DELETE CASCADE,
  amount numeric(12, 2) NOT NULL CHECK (amount > 0),
  paid_date date NOT NULL DEFAULT CURRENT_DATE,
  track_as_income boolean NOT NULL DEFAULT false,
  income_allocation text CHECK (
    income_allocation IS NULL OR income_allocation IN (
      'exclude',
      'budget',
      'wants',
      'emergency',
      'sinking',
      'split',
      'grocery',
      'utilities',
      'next_month'
    )
  ),
  income_id uuid REFERENCES public.income(id) ON DELETE SET NULL,
  note text,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_debt_payments_debt_id
  ON public.debt_payments(debt_id);

CREATE INDEX IF NOT EXISTS idx_debt_payments_user_id
  ON public.debt_payments(user_id);

CREATE INDEX IF NOT EXISTS idx_debt_payments_income_id
  ON public.debt_payments(income_id)
  WHERE income_id IS NOT NULL;

ALTER TABLE public.debt_payments ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view their own debt_payments" ON public.debt_payments;
CREATE POLICY "Users can view their own debt_payments"
  ON public.debt_payments FOR SELECT
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can insert their own debt_payments" ON public.debt_payments;
CREATE POLICY "Users can insert their own debt_payments"
  ON public.debt_payments FOR INSERT
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can update their own debt_payments" ON public.debt_payments;
CREATE POLICY "Users can update their own debt_payments"
  ON public.debt_payments FOR UPDATE
  USING ((SELECT auth.uid()) = user_id)
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can delete their own debt_payments" ON public.debt_payments;
CREATE POLICY "Users can delete their own debt_payments"
  ON public.debt_payments FOR DELETE
  USING ((SELECT auth.uid()) = user_id);

-- =====================================================================
-- 2. Early Recurring Pay columns & indexes on expenses and income
-- =====================================================================
ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS recurring_occurrence_date date;

ALTER TABLE public.income
  ADD COLUMN IF NOT EXISTS recurring_occurrence_date date;

CREATE INDEX IF NOT EXISTS idx_expenses_recurring_occ
  ON public.expenses(user_id, recurring_id, recurring_occurrence_date)
  WHERE recurring_id IS NOT NULL AND recurring_occurrence_date IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_income_recurring_occ
  ON public.income(user_id, recurring_id, recurring_occurrence_date)
  WHERE recurring_id IS NOT NULL AND recurring_occurrence_date IS NOT NULL;

-- =====================================================================
-- 3. Update public.process_due_recurring_transactions() for early pay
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

      IF v_rule.last_posted_date IS NOT NULL AND v_rule.last_posted_date >= v_due_date THEN
        v_skipped := v_skipped + 1;
        CONTINUE;
      END IF;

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
            AND (
              i.recurring_occurrence_date = v_due_date
              OR (
                i.recurring_occurrence_date IS NULL
                AND i.income_date >= v_month_start
                AND i.income_date <= v_month_end
              )
            )
        ) INTO v_already_exists;
      ELSE
        SELECT EXISTS (
          SELECT 1
          FROM public.expenses e
          WHERE e.user_id = v_rule.user_id
            AND e.recurring_id = v_rule.id
            AND (
              e.recurring_occurrence_date = v_due_date
              OR (
                e.recurring_occurrence_date IS NULL
                AND e.expense_date >= v_month_start
                AND e.expense_date <= v_month_end
              )
            )
        ) INTO v_already_exists;
      END IF;

      IF v_already_exists THEN
        UPDATE public.recurring_transactions
        SET last_posted_date = GREATEST(COALESCE(last_posted_date, v_due_date), v_due_date)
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
            recurring_occurrence_date,
            budget_allocation
          ) VALUES (
            v_rule.user_id,
            v_rule.wallet_id,
            v_rule.amount,
            coalesce(nullif(trim(v_rule.description), ''), 'Recurring Income'),
            v_due_date,
            v_rule.id,
            v_due_date,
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
            recurring_occurrence_date,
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
            v_due_date,
            coalesce(nullif(trim(v_rule.expense_class), ''), 'essential')
          );
        END IF;

        v_posted := v_posted + 1;
      EXCEPTION
        WHEN unique_violation THEN
          v_skipped := v_skipped + 1;
      END;

      UPDATE public.recurring_transactions
      SET last_posted_date = GREATEST(COALESCE(last_posted_date, v_due_date), v_due_date)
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
                AND (
                  i.recurring_occurrence_date = v_cursor
                  OR (
                    i.recurring_occurrence_date IS NULL
                    AND i.income_date = v_cursor
                  )
                )
            ) INTO v_already_exists;
          ELSE
            SELECT EXISTS (
              SELECT 1
              FROM public.expenses e
              WHERE e.user_id = v_rule.user_id
                AND e.recurring_id = v_rule.id
                AND (
                  e.recurring_occurrence_date = v_cursor
                  OR (
                    e.recurring_occurrence_date IS NULL
                    AND e.expense_date = v_cursor
                  )
                )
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
                  recurring_occurrence_date,
                  budget_allocation
                ) VALUES (
                  v_rule.user_id,
                  v_rule.wallet_id,
                  v_rule.amount,
                  coalesce(nullif(trim(v_rule.description), ''), 'Recurring Income'),
                  v_cursor,
                  v_rule.id,
                  v_cursor,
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
                  recurring_occurrence_date,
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
                  v_cursor,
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
        SET last_posted_date = GREATEST(COALESCE(last_posted_date, v_last_posted_to_record), v_last_posted_to_record)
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
-- 4. Smart Categories: budget_settings toggle, keyword memory table, backfill & RPCs
-- =====================================================================
ALTER TABLE public.budget_settings
  ADD COLUMN IF NOT EXISTS auto_sort_categories boolean NOT NULL DEFAULT true;

CREATE TABLE IF NOT EXISTS public.category_keyword_stats (
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  keyword text NOT NULL,
  keyword_type text NOT NULL CHECK (keyword_type IN ('phrase', 'token')),
  category_id uuid NOT NULL REFERENCES public.categories(id) ON DELETE CASCADE,
  hit_count int NOT NULL DEFAULT 1 CHECK (hit_count >= 1),
  last_used_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, keyword_type, keyword, category_id)
);

CREATE INDEX IF NOT EXISTS idx_cat_kw_stats_user
  ON public.category_keyword_stats(user_id);

CREATE INDEX IF NOT EXISTS idx_cat_kw_stats_category_id
  ON public.category_keyword_stats(category_id);

ALTER TABLE public.category_keyword_stats ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view their own category_keyword_stats" ON public.category_keyword_stats;
CREATE POLICY "Users can view their own category_keyword_stats"
  ON public.category_keyword_stats FOR SELECT
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can insert their own category_keyword_stats" ON public.category_keyword_stats;
CREATE POLICY "Users can insert their own category_keyword_stats"
  ON public.category_keyword_stats FOR INSERT
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can update their own category_keyword_stats" ON public.category_keyword_stats;
CREATE POLICY "Users can update their own category_keyword_stats"
  ON public.category_keyword_stats FOR UPDATE
  USING ((SELECT auth.uid()) = user_id)
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can delete their own category_keyword_stats" ON public.category_keyword_stats;
CREATE POLICY "Users can delete their own category_keyword_stats"
  ON public.category_keyword_stats FOR DELETE
  USING ((SELECT auth.uid()) = user_id);

-- Idempotent one-time backfill from existing public.expenses descriptions
DO $$
BEGIN
  -- Backfill full normalized phrases
  INSERT INTO public.category_keyword_stats (
    user_id,
    keyword,
    keyword_type,
    category_id,
    hit_count,
    last_used_at
  )
  SELECT
    e.user_id,
    phrase,
    'phrase',
    e.category_id,
    count(*)::int AS hit_count,
    max(coalesce(e.created_at, e.expense_date::timestamptz, now())) AS last_used_at
  FROM public.expenses e
  CROSS JOIN LATERAL (
    SELECT regexp_replace(lower(trim(coalesce(e.description, ''))), '\s+', ' ', 'g') AS phrase
  ) p
  WHERE e.category_id IS NOT NULL
    AND char_length(p.phrase) >= 2
  GROUP BY e.user_id, p.phrase, e.category_id
  ON CONFLICT (user_id, keyword_type, keyword, category_id) DO NOTHING;

  -- Backfill significant tokens (distinct per expense row)
  INSERT INTO public.category_keyword_stats (
    user_id,
    keyword,
    keyword_type,
    category_id,
    hit_count,
    last_used_at
  )
  SELECT
    per_exp.user_id,
    per_exp.token,
    'token',
    per_exp.category_id,
    count(*)::int AS hit_count,
    max(per_exp.used_at) AS last_used_at
  FROM (
    SELECT DISTINCT
      e.id,
      e.user_id,
      e.category_id,
      t.token,
      coalesce(e.created_at, e.expense_date::timestamptz, now()) AS used_at
    FROM public.expenses e
    CROSS JOIN LATERAL regexp_split_to_table(
      lower(trim(coalesce(e.description, ''))),
      '[^a-z0-9]+'
    ) AS t(token)
    WHERE e.category_id IS NOT NULL
      AND char_length(t.token) >= 3
      AND t.token !~ '^[0-9]+$'
      AND t.token NOT IN (
        'the',
        'for',
        'and',
        'with',
        'from',
        'paid',
        'payment',
        'buy',
        'bought',
        'order'
      )
  ) per_exp
  GROUP BY per_exp.user_id, per_exp.token, per_exp.category_id
  ON CONFLICT (user_id, keyword_type, keyword, category_id) DO NOTHING;
END $$;

-- RPC: record_category_keyword_usage
CREATE OR REPLACE FUNCTION public.record_category_keyword_usage(
  p_description text,
  p_category_id uuid
)
RETURNS void
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_phrase text;
  v_token text;
BEGIN
  IF v_uid IS NULL OR p_category_id IS NULL OR p_description IS NULL THEN
    RETURN;
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM public.categories c
    WHERE c.id = p_category_id
      AND c.user_id = v_uid
  ) THEN
    RETURN;
  END IF;

  v_phrase := regexp_replace(lower(trim(p_description)), '\s+', ' ', 'g');
  IF char_length(v_phrase) < 2 THEN
    RETURN;
  END IF;

  INSERT INTO public.category_keyword_stats (
    user_id,
    keyword,
    keyword_type,
    category_id,
    hit_count,
    last_used_at
  )
  VALUES (v_uid, v_phrase, 'phrase', p_category_id, 1, now())
  ON CONFLICT (user_id, keyword_type, keyword, category_id)
  DO UPDATE SET
    hit_count = public.category_keyword_stats.hit_count + 1,
    last_used_at = now();

  FOR v_token IN
    SELECT DISTINCT tok
    FROM regexp_split_to_table(v_phrase, '[^a-z0-9]+') AS tok
    WHERE char_length(tok) >= 3
      AND tok !~ '^[0-9]+$'
      AND tok NOT IN (
        'the',
        'for',
        'and',
        'with',
        'from',
        'paid',
        'payment',
        'buy',
        'bought',
        'order'
      )
  LOOP
    INSERT INTO public.category_keyword_stats (
      user_id,
      keyword,
      keyword_type,
      category_id,
      hit_count,
      last_used_at
    )
    VALUES (v_uid, v_token, 'token', p_category_id, 1, now())
    ON CONFLICT (user_id, keyword_type, keyword, category_id)
    DO UPDATE SET
      hit_count = public.category_keyword_stats.hit_count + 1,
      last_used_at = now();
  END LOOP;
END;
$$;

REVOKE ALL ON FUNCTION public.record_category_keyword_usage(text, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.record_category_keyword_usage(text, uuid) TO authenticated;

-- RPC: get_category_usage_summary
CREATE OR REPLACE FUNCTION public.get_category_usage_summary()
RETURNS TABLE (
  category_id uuid,
  recent_count bigint,
  total_count bigint
)
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
BEGIN
  IF v_uid IS NULL THEN
    RETURN;
  END IF;

  RETURN QUERY
  SELECT
    e.category_id,
    count(*) FILTER (WHERE e.expense_date >= (CURRENT_DATE - 90))::bigint AS recent_count,
    count(*)::bigint AS total_count
  FROM public.expenses e
  WHERE e.user_id = v_uid
    AND e.category_id IS NOT NULL
  GROUP BY e.category_id;
END;
$$;

REVOKE ALL ON FUNCTION public.get_category_usage_summary() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_category_usage_summary() TO authenticated;
