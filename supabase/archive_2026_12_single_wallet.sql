-- Archive historical data (Aug-Nov 2026) and transition owner account to single-wallet mode
-- Ledger start: December 2026 (2026-12-01)
-- Runs as a single atomic migration transaction.

-- 1. Create private archive schema and tables (no foreign keys, RLS enabled with no policies)
create schema if not exists archive;

create table if not exists archive.wallets (
  like public.wallets including defaults,
  archived_at timestamptz default now()
);

create table if not exists archive.expenses (
  like public.expenses including defaults,
  archived_at timestamptz default now()
);

create table if not exists archive.income (
  like public.income including defaults,
  archived_at timestamptz default now()
);

create table if not exists archive.recurring_transactions (
  like public.recurring_transactions including defaults,
  archived_at timestamptz default now()
);

alter table archive.wallets enable row level security;
alter table archive.expenses enable row level security;
alter table archive.income enable row level security;
alter table archive.recurring_transactions enable row level security;

revoke all on schema archive from public, anon, authenticated;
revoke all on all tables in schema archive from public, anon, authenticated;

-- 2-6. Atomic archive, recurring cleanup, catch-up handling, and wallet pruning for owner account
do $migration$
declare
  v_owner_id constant uuid := 'f2056603-3e48-4376-aa28-6e5c2a92a774';
  v_primary_wallet_id constant uuid := '662416bc-e710-450e-8d40-814b507eadf3';
  v_archived_wallet_ids constant uuid[] := array[
    'a7cd1e26-2fb2-487b-99c1-12b5cf211d51'::uuid,
    '4de97acc-01c5-40fa-858b-eda55cb2e85c'::uuid
  ];
  v_cutoff_date constant date := date '2026-12-01';
  v_catchup_date constant date := date '2026-11-29';

  v_kept_recurring_count int;
  v_kept_distinct_count int;
  v_google_one public.recurring_transactions%rowtype;
  v_google_one_count int;
  v_google_one_already_archived boolean;
  v_ref_expenses int;
  v_ref_income int;
  v_ref_recurring int;
  v_remaining_wallets int;
begin
  -- Guard: confirm primary wallet exists for owner before modifying anything
  if not exists (
    select 1
    from public.wallets
    where user_id = v_owner_id
      and id = v_primary_wallet_id
  ) then
    raise exception 'Primary wallet % not found for owner %', v_primary_wallet_id, v_owner_id;
  end if;

  -- 2. Snapshot all owner wallets and recurring_transactions into archive.*
  insert into archive.wallets
  select w.*, now()
  from public.wallets w
  where w.user_id = v_owner_id;

  insert into archive.recurring_transactions
  select r.*, now()
  from public.recurring_transactions r
  where r.user_id = v_owner_id;

  -- 3. Archive and remove pre-Dec-2026 or deprecated-wallet expenses and income for owner
  with moved_expenses as (
    delete from public.expenses
    where user_id = v_owner_id
      and (
        expense_date < v_cutoff_date
        or wallet_id = any(v_archived_wallet_ids)
      )
    returning *
  )
  insert into archive.expenses
  select m.*, now()
  from moved_expenses m;

  with moved_income as (
    delete from public.income
    where user_id = v_owner_id
      and (
        income_date < v_cutoff_date
        or wallet_id = any(v_archived_wallet_ids)
      )
    returning *
  )
  insert into archive.income
  select m.*, now()
  from moved_income m;

  -- 4. Keep only the 3 active recurring rules (case-insensitive match) and assign to primary wallet
  delete from public.recurring_transactions
  where user_id = v_owner_id
    and lower(trim(coalesce(description, ''))) not in (
      'google one',
      'youtube premium',
      'byd seagull loan'
    );

  select
    count(*),
    count(distinct lower(trim(coalesce(description, ''))))
  into v_kept_recurring_count, v_kept_distinct_count
  from public.recurring_transactions
  where user_id = v_owner_id;

  if v_kept_recurring_count <> 3 or v_kept_distinct_count <> 3 then
    raise exception 'Expected exactly 3 distinct kept recurring_transactions for owner %, found total=% distinct=%',
      v_owner_id, v_kept_recurring_count, v_kept_distinct_count;
  end if;

  update public.recurring_transactions
  set wallet_id = v_primary_wallet_id
  where user_id = v_owner_id;

  -- 5. Google One catch-up handling for 2026-11-29 (leave YouTube Premium and BYD Seagull Loan unchanged)
  select count(*)
  into v_google_one_count
  from public.recurring_transactions
  where user_id = v_owner_id
    and lower(trim(coalesce(description, ''))) = 'google one';

  if v_google_one_count <> 1 then
    raise exception 'Expected exactly 1 Google One recurring rule for owner %, found %',
      v_owner_id, v_google_one_count;
  end if;

  select *
  into v_google_one
  from public.recurring_transactions
  where user_id = v_owner_id
    and lower(trim(coalesce(description, ''))) = 'google one';

  if v_google_one.last_posted_date is null or v_google_one.last_posted_date::date < v_catchup_date then
    select exists (
      select 1
      from archive.expenses
      where user_id = v_owner_id
        and expense_date = v_catchup_date
        and (
          recurring_id = v_google_one.id
          or lower(trim(coalesce(description, ''))) = 'google one'
        )
    )
    into v_google_one_already_archived;

    if not v_google_one_already_archived then
      insert into archive.expenses (
        user_id,
        wallet_id,
        category_id,
        payment_method_id,
        amount,
        description,
        expense_date,
        is_recurring,
        recurring_id
      )
      values (
        v_owner_id,
        v_primary_wallet_id,
        v_google_one.category_id,
        v_google_one.payment_method_id,
        v_google_one.amount,
        coalesce(v_google_one.description, 'Google One'),
        v_catchup_date,
        true,
        v_google_one.id
      );
    end if;

    update public.recurring_transactions
    set last_posted_date = v_catchup_date
    where id = v_google_one.id
      and user_id = v_owner_id;
  end if;

  -- 6. Assert zero references remain to deprecated wallets before deleting them (prevents ON DELETE CASCADE loss)
  select count(*) into v_ref_expenses
  from public.expenses
  where wallet_id = any(v_archived_wallet_ids);

  select count(*) into v_ref_income
  from public.income
  where wallet_id = any(v_archived_wallet_ids);

  select count(*) into v_ref_recurring
  from public.recurring_transactions
  where wallet_id = any(v_archived_wallet_ids);

  if v_ref_expenses <> 0 or v_ref_income <> 0 or v_ref_recurring <> 0 then
    raise exception 'Aborting wallet delete: references remain (expenses=%, income=%, recurring=%)',
      v_ref_expenses, v_ref_income, v_ref_recurring;
  end if;

  delete from public.wallets
  where user_id = v_owner_id
    and id = any(v_archived_wallet_ids);

  select count(*)
  into v_remaining_wallets
  from public.wallets
  where user_id = v_owner_id;

  if v_remaining_wallets <> 1 or not exists (
    select 1
    from public.wallets
    where user_id = v_owner_id
      and id = v_primary_wallet_id
  ) then
    raise exception 'Expected exactly 1 wallet (%) remaining for owner %, found count=%',
      v_primary_wallet_id, v_owner_id, v_remaining_wallets;
  end if;
end;
$migration$;

-- 7. Update seed_default_data so new users start with a single default wallet
create or replace function public.seed_default_data(p_user_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  -- Insert default wallet
  insert into public.wallets (user_id, name, color, sort_order) values
    (p_user_id, 'My Wallet', '#28C991', 1);

  -- Insert default categories
  insert into public.categories (user_id, name, icon, sort_order) values
    (p_user_id, 'Bills', '💳', 1),
    (p_user_id, 'Grocery', '🛒', 2),
    (p_user_id, 'Healthcare', '❤️', 3),
    (p_user_id, 'Games', '🎮', 4);

  -- Insert default payment methods
  insert into public.payment_methods (user_id, type, label, sort_order) values
    (p_user_id, 'cash', 'Cash', 1),
    (p_user_id, 'debit', 'Maribank', 2),
    (p_user_id, 'debit', 'GoTyme', 3),
    (p_user_id, 'debit', 'GCash', 4);
end;
$$;
