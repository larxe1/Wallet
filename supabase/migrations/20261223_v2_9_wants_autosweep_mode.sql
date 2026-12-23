-- WalletWatch v2.9 Migration
-- Configurable Prior-Month Leftover Wants Auto-Sweep mode on public.budget_settings.
-- INSTRUCTIONS: Run this entire script in the Supabase SQL Editor.
-- Strictly additive and idempotent (safe to re-run). Does NOT touch audiobook_* or archive.* tables.

ALTER TABLE public.budget_settings
  ADD COLUMN IF NOT EXISTS wants_sweep_mode text NOT NULL DEFAULT 'split_50_50';

ALTER TABLE public.budget_settings
  DROP CONSTRAINT IF EXISTS budget_settings_wants_sweep_mode_check;

ALTER TABLE public.budget_settings
  ADD CONSTRAINT budget_settings_wants_sweep_mode_check
  CHECK (wants_sweep_mode IN ('split_50_50', 'emergency_100', 'wants_100', 'manual'));
