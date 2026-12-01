-- WalletWatch / Money Tracker v1.4.0 Migration
-- Zero-based budget ("Money Left"), Sinking Funds, Variable Bills, and Calendar-based Recurring Engine
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor. It is idempotent and safe to re-run.

-- =====================================================================
-- 1. Idempotent cleanup of accidental Nov 30 expense
-- =====================================================================
DELETE FROM public.expenses
WHERE id = 'c33f0634-c372-4e10-9b5f-2f4e42d25cb4'
  AND user_id = 'f2056603-3e48-4376-aa28-6e5c2a92a774'
  AND expense_date = '2026-11-30';

-- =====================================================================
-- 2. Extend public.expenses
-- =====================================================================
ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS expense_class text NOT NULL DEFAULT 'non_essential';

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.expenses'::regclass
      AND conname = 'expenses_expense_class_check'
  ) THEN
    ALTER TABLE public.expenses
      ADD CONSTRAINT expenses_expense_class_check
      CHECK (expense_class IN ('essential', 'non_essential'));
  END IF;
END $$;

ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS variable_bill_id uuid REFERENCES public.recurring_transactions(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_expenses_variable_bill
  ON public.expenses(user_id, variable_bill_id);

CREATE INDEX IF NOT EXISTS idx_expenses_recurring_id
  ON public.expenses(user_id, recurring_id);

-- Backfill essential categories on existing expenses
UPDATE public.expenses e
SET expense_class = 'essential'
FROM public.categories c
WHERE e.category_id = c.id
  AND lower(trim(c.name)) IN (
    'bills',
    'rent',
    'loan',
    'grocery',
    'healthcare',
    'transportation'
  );

-- =====================================================================
-- 3. Extend public.income
-- =====================================================================
ALTER TABLE public.income
  ADD COLUMN IF NOT EXISTS recurring_id uuid REFERENCES public.recurring_transactions(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_income_recurring_id
  ON public.income(user_id, recurring_id);

-- =====================================================================
-- 4. Extend public.recurring_transactions
-- =====================================================================
ALTER TABLE public.recurring_transactions
  ADD COLUMN IF NOT EXISTS expense_class text NOT NULL DEFAULT 'essential';

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.recurring_transactions'::regclass
      AND conname = 'recurring_transactions_expense_class_check'
  ) THEN
    ALTER TABLE public.recurring_transactions
      ADD CONSTRAINT recurring_transactions_expense_class_check
      CHECK (expense_class IN ('essential', 'non_essential'));
  END IF;
END $$;

ALTER TABLE public.recurring_transactions
  ADD COLUMN IF NOT EXISTS end_of_month boolean NOT NULL DEFAULT false;

ALTER TABLE public.recurring_transactions
  ADD COLUMN IF NOT EXISTS is_variable_bill boolean NOT NULL DEFAULT false;

ALTER TABLE public.recurring_transactions
  ADD COLUMN IF NOT EXISTS spillover_wants_pct numeric(5, 2) NOT NULL DEFAULT 50.00;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.recurring_transactions'::regclass
      AND conname = 'recurring_transactions_spillover_wants_pct_check'
  ) THEN
    ALTER TABLE public.recurring_transactions
      ADD CONSTRAINT recurring_transactions_spillover_wants_pct_check
      CHECK (spillover_wants_pct >= 0 AND spillover_wants_pct <= 100);
  END IF;
END $$;

-- Update frequency_type CHECK constraint to allow all 5 cadence types
DO $$
DECLARE
  c record;
BEGIN
  FOR c IN
    SELECT conname
    FROM pg_constraint
    WHERE conrelid = 'public.recurring_transactions'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) ILIKE '%frequency_type%'
  LOOP
    EXECUTE format('ALTER TABLE public.recurring_transactions DROP CONSTRAINT IF EXISTS %I', c.conname);
  END LOOP;

  ALTER TABLE public.recurring_transactions
    ADD CONSTRAINT recurring_transactions_frequency_type_check
    CHECK (frequency_type IN ('monthly', 'interval', 'flexible_monthly', 'semi_annual', 'annual'));
END $$;

-- Backfill non-essential categories on recurring expense rules
UPDATE public.recurring_transactions r
SET expense_class = 'non_essential'
FROM public.categories c
WHERE r.category_id = c.id
  AND lower(r.type) = 'expense'
  AND lower(trim(c.name)) IN (
    'subscription',
    'games',
    'restaurant',
    'clothing',
    'technology',
    'service',
    'household items'
  );

-- =====================================================================
-- 5. Create public.budget_settings
-- =====================================================================
CREATE TABLE IF NOT EXISTS public.budget_settings (
  user_id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  emergency_mode text NOT NULL DEFAULT 'percent' CHECK (emergency_mode IN ('percent', 'fixed')),
  emergency_value numeric(12, 2) NOT NULL DEFAULT 20.00 CHECK (emergency_value >= 0),
  emergency_current_balance numeric(12, 2) NOT NULL DEFAULT 0.00 CHECK (emergency_current_balance >= 0),
  emergency_target numeric(12, 2) NOT NULL DEFAULT 0.00 CHECK (emergency_target >= 0),
  default_spillover_wants_pct numeric(5, 2) NOT NULL DEFAULT 50.00 CHECK (default_spillover_wants_pct >= 0 AND default_spillover_wants_pct <= 100),
  updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.budget_settings ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view their own budget_settings" ON public.budget_settings;
CREATE POLICY "Users can view their own budget_settings"
  ON public.budget_settings FOR SELECT
  USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can insert their own budget_settings" ON public.budget_settings;
CREATE POLICY "Users can insert their own budget_settings"
  ON public.budget_settings FOR INSERT
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can update their own budget_settings" ON public.budget_settings;
CREATE POLICY "Users can update their own budget_settings"
  ON public.budget_settings FOR UPDATE
  USING (auth.uid() = user_id)
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can delete their own budget_settings" ON public.budget_settings;
CREATE POLICY "Users can delete their own budget_settings"
  ON public.budget_settings FOR DELETE
  USING (auth.uid() = user_id);

-- =====================================================================
-- 6. Create public.sinking_funds
-- =====================================================================
CREATE TABLE IF NOT EXISTS public.sinking_funds (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  name text NOT NULL,
  target_amount numeric(12, 2) NOT NULL CHECK (target_amount > 0),
  saved_amount numeric(12, 2) NOT NULL DEFAULT 0.00 CHECK (saved_amount >= 0),
  target_date date NOT NULL,
  cadence text NOT NULL DEFAULT 'one_time' CHECK (cadence IN ('one_time', 'semi_annual', 'annual')),
  monthly_override numeric(12, 2) CHECK (monthly_override IS NULL OR monthly_override >= 0),
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_sinking_funds_user_active
  ON public.sinking_funds(user_id, is_active);

ALTER TABLE public.sinking_funds ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view their own sinking_funds" ON public.sinking_funds;
CREATE POLICY "Users can view their own sinking_funds"
  ON public.sinking_funds FOR SELECT
  USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can insert their own sinking_funds" ON public.sinking_funds;
CREATE POLICY "Users can insert their own sinking_funds"
  ON public.sinking_funds FOR INSERT
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can update their own sinking_funds" ON public.sinking_funds;
CREATE POLICY "Users can update their own sinking_funds"
  ON public.sinking_funds FOR UPDATE
  USING (auth.uid() = user_id)
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can delete their own sinking_funds" ON public.sinking_funds;
CREATE POLICY "Users can delete their own sinking_funds"
  ON public.sinking_funds FOR DELETE
  USING (auth.uid() = user_id);

-- =====================================================================
-- 7. Create public.variable_bill_months
-- =====================================================================
CREATE TABLE IF NOT EXISTS public.variable_bill_months (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  recurring_id uuid NOT NULL REFERENCES public.recurring_transactions(id) ON DELETE CASCADE,
  year int NOT NULL,
  month int NOT NULL CHECK (month BETWEEN 1 AND 12),
  is_settled boolean NOT NULL DEFAULT false,
  settled_at timestamptz,
  UNIQUE (user_id, recurring_id, year, month)
);

CREATE INDEX IF NOT EXISTS idx_variable_bill_months_user_ym
  ON public.variable_bill_months(user_id, year, month);

ALTER TABLE public.variable_bill_months ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view their own variable_bill_months" ON public.variable_bill_months;
CREATE POLICY "Users can view their own variable_bill_months"
  ON public.variable_bill_months FOR SELECT
  USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can insert their own variable_bill_months" ON public.variable_bill_months;
CREATE POLICY "Users can insert their own variable_bill_months"
  ON public.variable_bill_months FOR INSERT
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can update their own variable_bill_months" ON public.variable_bill_months;
CREATE POLICY "Users can update their own variable_bill_months"
  ON public.variable_bill_months FOR UPDATE
  USING (auth.uid() = user_id)
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can delete their own variable_bill_months" ON public.variable_bill_months;
CREATE POLICY "Users can delete their own variable_bill_months"
  ON public.variable_bill_months FOR DELETE
  USING (auth.uid() = user_id);
