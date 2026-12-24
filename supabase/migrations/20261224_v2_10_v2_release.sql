-- WalletWatch v2.10 Migration (v2.0 Release)
-- Category Monthly Caps, Two-Way Debts (Owed to Me / I Owe), Debt Repayment Expense Tracking,
-- Quick Expense Templates, and Private Receipt Attachments (Storage Bucket + RLS).
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor.
-- Strictly additive and idempotent (safe to re-run). Does NOT touch audiobook_* or archive.* tables.

-- =====================================================================
-- 1. Category Monthly Caps (public.categories)
-- =====================================================================
ALTER TABLE public.categories
  ADD COLUMN IF NOT EXISTS monthly_cap numeric(12, 2) CHECK (monthly_cap IS NULL OR monthly_cap > 0);

-- =====================================================================
-- 2. Two-Way Debts & Repayment Expense Tracking (public.debts, public.debt_payments)
-- =====================================================================
ALTER TABLE public.debts
  ADD COLUMN IF NOT EXISTS direction text NOT NULL DEFAULT 'owed_to_me' CHECK (direction IN ('owed_to_me', 'i_owe'));

CREATE INDEX IF NOT EXISTS idx_debts_user_direction_status
  ON public.debts(user_id, direction, status);

ALTER TABLE public.debt_payments
  ADD COLUMN IF NOT EXISTS track_as_expense boolean NOT NULL DEFAULT false;

ALTER TABLE public.debt_payments
  ADD COLUMN IF NOT EXISTS expense_id uuid REFERENCES public.expenses(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_debt_payments_expense_id
  ON public.debt_payments(expense_id)
  WHERE expense_id IS NOT NULL;

-- =====================================================================
-- 3. Quick Expense Templates (public.expense_templates)
-- =====================================================================
CREATE TABLE IF NOT EXISTS public.expense_templates (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  name text NOT NULL,
  amount numeric(12, 2) NOT NULL CHECK (amount > 0),
  description text,
  category_id uuid REFERENCES public.categories(id) ON DELETE SET NULL,
  payment_method_id uuid REFERENCES public.payment_methods(id) ON DELETE SET NULL,
  expense_class text NOT NULL DEFAULT 'non_essential' CHECK (expense_class IN ('essential', 'non_essential')),
  sort_order int NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_expense_templates_user_sort
  ON public.expense_templates(user_id, sort_order, created_at);

ALTER TABLE public.expense_templates ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view their own expense_templates" ON public.expense_templates;
CREATE POLICY "Users can view their own expense_templates"
  ON public.expense_templates FOR SELECT
  USING ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can insert their own expense_templates" ON public.expense_templates;
CREATE POLICY "Users can insert their own expense_templates"
  ON public.expense_templates FOR INSERT
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can update their own expense_templates" ON public.expense_templates;
CREATE POLICY "Users can update their own expense_templates"
  ON public.expense_templates FOR UPDATE
  USING ((SELECT auth.uid()) = user_id)
  WITH CHECK ((SELECT auth.uid()) = user_id);

DROP POLICY IF EXISTS "Users can delete their own expense_templates" ON public.expense_templates;
CREATE POLICY "Users can delete their own expense_templates"
  ON public.expense_templates FOR DELETE
  USING ((SELECT auth.uid()) = user_id);

-- =====================================================================
-- 4. Receipt Attachments (columns + private Storage bucket & RLS)
-- =====================================================================
ALTER TABLE public.expenses
  ADD COLUMN IF NOT EXISTS receipt_path text;

ALTER TABLE public.debts
  ADD COLUMN IF NOT EXISTS receipt_path text;

INSERT INTO storage.buckets (id, name, public)
VALUES ('receipts', 'receipts', false)
ON CONFLICT (id) DO NOTHING;

DROP POLICY IF EXISTS "Users can view their own receipts" ON storage.objects;
CREATE POLICY "Users can view their own receipts"
  ON storage.objects FOR SELECT
  TO authenticated
  USING (
    bucket_id = 'receipts'
    AND (storage.foldername(name))[1] = (SELECT auth.uid())::text
  );

DROP POLICY IF EXISTS "Users can upload their own receipts" ON storage.objects;
CREATE POLICY "Users can upload their own receipts"
  ON storage.objects FOR INSERT
  TO authenticated
  WITH CHECK (
    bucket_id = 'receipts'
    AND (storage.foldername(name))[1] = (SELECT auth.uid())::text
  );

DROP POLICY IF EXISTS "Users can update their own receipts" ON storage.objects;
CREATE POLICY "Users can update their own receipts"
  ON storage.objects FOR UPDATE
  TO authenticated
  USING (
    bucket_id = 'receipts'
    AND (storage.foldername(name))[1] = (SELECT auth.uid())::text
  )
  WITH CHECK (
    bucket_id = 'receipts'
    AND (storage.foldername(name))[1] = (SELECT auth.uid())::text
  );

DROP POLICY IF EXISTS "Users can delete their own receipts" ON storage.objects;
CREATE POLICY "Users can delete their own receipts"
  ON storage.objects FOR DELETE
  TO authenticated
  USING (
    bucket_id = 'receipts'
    AND (storage.foldername(name))[1] = (SELECT auth.uid())::text
  );
