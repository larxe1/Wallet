-- WalletWatch v2.4 Migration
-- Utilities budget cap (Option 4A), 'utilities' income allocation, and inter-bucket transfers (EF Option 1B)
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor. It is idempotent and safe to re-run.

-- =====================================================================
-- 1. Extend public.budget_settings with utilities_budget
-- =====================================================================
ALTER TABLE public.budget_settings
  ADD COLUMN IF NOT EXISTS utilities_budget numeric(12, 2) NOT NULL DEFAULT 0.00
  CHECK (utilities_budget >= 0);

-- =====================================================================
-- 2. Extend public.income budget_allocation CHECK constraint with 'utilities'
-- =====================================================================
ALTER TABLE public.income
  DROP CONSTRAINT IF EXISTS income_budget_allocation_check;

ALTER TABLE public.income
  ADD CONSTRAINT income_budget_allocation_check
  CHECK (
    budget_allocation IN (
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
  );

-- =====================================================================
-- 3. Create public.bucket_transfers with index & RLS policies
-- =====================================================================
CREATE TABLE IF NOT EXISTS public.bucket_transfers (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  transfer_date date NOT NULL DEFAULT current_date,
  from_bucket text NOT NULL CHECK (
    from_bucket IN ('emergency', 'grocery', 'utilities', 'wants', 'sinking', 'monthly_ef_plan')
  ),
  from_sinking_fund_id uuid REFERENCES public.sinking_funds(id) ON DELETE SET NULL,
  to_bucket text NOT NULL CHECK (
    to_bucket IN ('emergency', 'grocery', 'utilities', 'wants', 'sinking')
  ),
  to_sinking_fund_id uuid REFERENCES public.sinking_funds(id) ON DELETE SET NULL,
  amount numeric(12, 2) NOT NULL CHECK (amount > 0),
  note text,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_bucket_transfers_user_date
  ON public.bucket_transfers(user_id, transfer_date);

ALTER TABLE public.bucket_transfers ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view their own bucket_transfers" ON public.bucket_transfers;
CREATE POLICY "Users can view their own bucket_transfers"
  ON public.bucket_transfers FOR SELECT
  USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can insert their own bucket_transfers" ON public.bucket_transfers;
CREATE POLICY "Users can insert their own bucket_transfers"
  ON public.bucket_transfers FOR INSERT
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can update their own bucket_transfers" ON public.bucket_transfers;
CREATE POLICY "Users can update their own bucket_transfers"
  ON public.bucket_transfers FOR UPDATE
  USING (auth.uid() = user_id)
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can delete their own bucket_transfers" ON public.bucket_transfers;
CREATE POLICY "Users can delete their own bucket_transfers"
  ON public.bucket_transfers FOR DELETE
  USING (auth.uid() = user_id);
