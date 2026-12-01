-- WalletWatch / Money Tracker v2.2 Migration
-- Add configurable Grocery Budget to budget_settings and restrict Essential Commitments to recurring/variable-bill expenses.
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor. It is idempotent and safe to re-run.

ALTER TABLE public.budget_settings
  ADD COLUMN IF NOT EXISTS grocery_budget numeric(12,2) NOT NULL DEFAULT 8000.00;

UPDATE public.expenses
SET expense_class = 'non_essential'
WHERE COALESCE(is_recurring, false) = false
  AND recurring_id IS NULL
  AND variable_bill_id IS NULL
  AND expense_class = 'essential';
