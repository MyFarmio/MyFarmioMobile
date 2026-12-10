-- Store the inventory storage location using the field sent by mobile.
-- This is additive and preserves all existing inventory rows.
alter table public.inventory_items
    add column if not exists storage_location text;

notify pgrst, 'reload schema';
