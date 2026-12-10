-- The mobile/web reproductive status options must exist in the database enum.
-- These are additive values; existing animal records are not rewritten.
alter type public.reproductive_status add value if not exists 'served';
alter type public.reproductive_status add value if not exists 'dry';
alter type public.reproductive_status add value if not exists 'calving';

notify pgrst, 'reload schema';
