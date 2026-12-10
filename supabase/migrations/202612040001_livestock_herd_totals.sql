-- Keep the herd's summary columns derived from its active animal records.
-- This migration adds no columns and does not rewrite existing herd summaries.
create or replace function public.sync_livestock_herd_totals()
returns trigger
language plpgsql
security definer
set search_path = pg_catalog, public
as $$
declare
    old_herd_id public.livestock_herds.id%type;
    old_org_id public.livestock_herds.organization_id%type;
    new_herd_id public.livestock_herds.id%type;
    new_org_id public.livestock_herds.organization_id%type;
begin
    if tg_op <> 'INSERT' then
        old_herd_id := old.herd_id;
        old_org_id := old.organization_id;
    end if;
    if tg_op <> 'DELETE' then
        new_herd_id := new.herd_id;
        new_org_id := new.organization_id;
    end if;

    if old_herd_id is not null then
        update public.livestock_herds as herd
        set quantity = totals.animal_count,
            average_weight_kg = totals.average_weight
        from (
            select count(*)::integer as animal_count,
                   case when count(weight_kg) = 0 then null
                        else round(avg(weight_kg))::integer end as average_weight
            from public.livestock_animals
            where herd_id = old_herd_id
              and organization_id = old_org_id
              and deleted_at is null
        ) as totals
        where herd.id = old_herd_id
          and herd.organization_id = old_org_id;
    end if;

    if new_herd_id is not null
       and (old_herd_id is distinct from new_herd_id
            or old_org_id is distinct from new_org_id) then
        update public.livestock_herds as herd
        set quantity = totals.animal_count,
            average_weight_kg = totals.average_weight
        from (
            select count(*)::integer as animal_count,
                   case when count(weight_kg) = 0 then null
                        else round(avg(weight_kg))::integer end as average_weight
            from public.livestock_animals
            where herd_id = new_herd_id
              and organization_id = new_org_id
              and deleted_at is null
        ) as totals
        where herd.id = new_herd_id
          and herd.organization_id = new_org_id;
    end if;

    if tg_op = 'DELETE' then return old; end if;
    return new;
end;
$$;

drop trigger if exists livestock_animals_sync_herd_totals on public.livestock_animals;
create trigger livestock_animals_sync_herd_totals
after insert or update or delete on public.livestock_animals
for each row execute function public.sync_livestock_herd_totals();

-- One-time reconciliation: only derived herd summaries are recalculated;
-- animal rows and their other fields remain untouched.
update public.livestock_herds as herd
set quantity = totals.animal_count,
    average_weight_kg = totals.average_weight
from (
    select herd_id,
           organization_id,
           count(*)::integer as animal_count,
           case when count(weight_kg) = 0 then null
                else round(avg(weight_kg))::integer end as average_weight
    from public.livestock_animals
    where deleted_at is null
    group by herd_id, organization_id
) as totals
where herd.id = totals.herd_id
  and herd.organization_id = totals.organization_id;

update public.livestock_herds as herd
set quantity = 0,
    average_weight_kg = null
where not exists (
    select 1
    from public.livestock_animals as animal
    where animal.herd_id = herd.id
      and animal.organization_id = herd.organization_id
      and animal.deleted_at is null
);
