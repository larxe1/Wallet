-- WalletWatch / Money Tracker v1.4.1 Migration
-- Separate budgeted income from non-budgeted cash and support direct income allocation
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor. It is idempotent and safe to re-run.

ALTER TABLE public.income
  ADD COLUMN IF NOT EXISTS budget_allocation text NOT NULL DEFAULT 'exclude';

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.income'::regclass
      AND conname = 'income_budget_allocation_check'
  ) THEN
    ALTER TABLE public.income
      ADD CONSTRAINT income_budget_allocation_check
      CHECK (budget_allocation IN ('exclude', 'budget', 'wants', 'emergency', 'sinking'));
  END IF;
END $$;

ALTER TABLE public.income
  ADD COLUMN IF NOT EXISTS sinking_fund_id uuid REFERENCES public.sinking_funds(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_income_budget_allocation
  ON public.income(user_id, budget_allocation);

-- Backfill existing recurring-linked income (e.g., Padala) to 'budget'.
-- Legacy manual entries without recurring_id remain 'exclude' (Cash Only) unless edited by user.
UPDATE public.income
SET budget_allocation = 'budget'
WHERE recurring_id IS NOT NULL
  AND budget_allocation = 'exclude';
