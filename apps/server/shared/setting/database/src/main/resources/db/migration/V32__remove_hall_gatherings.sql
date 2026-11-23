-- Events belong only to studios; the confirmed empty table needs no data migration.
alter table gathering drop constraint gathering_no_overlap;
drop index gathering_venue_starts_idx;
drop index gathering_past_idx;
-- Dropping these columns also removes their hall/discriminator check constraints.
alter table gathering drop column venue_kind, drop column venue_key;
alter table gathering alter column studio_id set not null;
alter table gathering add constraint gathering_no_overlap exclude using gist
 (studio_id with =, tstzrange(starts_at,effective_ends_at,'[)') with &&) where (cancelled_at is null);
create index gathering_venue_starts_idx on gathering (studio_id,starts_at) where cancelled_at is null;
create index gathering_past_idx on gathering (studio_id,(coalesce(cancelled_at,effective_ends_at)) desc);
