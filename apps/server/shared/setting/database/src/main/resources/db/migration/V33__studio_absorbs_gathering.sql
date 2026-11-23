-- The event aggregate now belongs to studio. Social's message.gathering_id and message indexes stay unchanged.
alter table gathering rename to studio_event;

-- Include PostgreSQL's generated primary-key/check names as well as the named exclusion constraint.
-- Renaming a primary-key/exclusion constraint also renames its backing index.
do $$
declare
    old_name text;
begin
    for old_name in
        select conname from pg_constraint
        where conrelid = 'studio_event'::regclass and conname like 'gathering_%'
    loop
        execute format('alter table studio_event rename constraint %I to %I',
            old_name, 'studio_event_' || substring(old_name from 11));
    end loop;
end $$;

alter index gathering_venue_starts_idx rename to studio_event_venue_starts_idx;
alter index gathering_visible_end_idx rename to studio_event_visible_end_idx;
alter index gathering_past_idx rename to studio_event_past_idx;
alter index gathering_purge_idx rename to studio_event_purge_idx;
alter index gathering_client_uniq rename to studio_event_client_uniq;
