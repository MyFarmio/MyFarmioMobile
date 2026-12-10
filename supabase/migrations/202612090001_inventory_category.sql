-- Reconcile the mobile/web inventory category field without rewriting existing rows.
-- If the column already exists, the statement is a no-op and the cache reload still runs.
alter table public.inventory_items
    add column if not exists category text;

notify pgrst, 'reload schema';
