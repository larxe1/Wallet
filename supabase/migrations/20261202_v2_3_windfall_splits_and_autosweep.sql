-- WalletWatch v2.3 Migration
-- Windfall & custom split income allocations, month-end auto-sweep support, and emergency fund expense tag
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor. It is idempotent and safe to re-run.

ALTER TABLE public.income
  DROP CONSTRAINT IF EXISTS income_budget_allocation_check;

ALTER TABLE public.income
  ADD CONSTRAINT income_budget_allocation_check
  CHECK (budget_allocation IN ('exclude', 'budget', 'wants', 'emergency', 'sinking', 'split', 'grocery', 'next_month'));

ALTER TABLE public.income
  ADD COLUMN IF NOT EXISTS allocation_splits jsonb DEFAULT NULL;

ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS use_emergency_fund boolean NOT NULL DEFAULT false;
