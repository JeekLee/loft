-- Both hall and studio entries share playback_item. YouTube removal follows in S2.
alter table playback_item drop constraint playback_item_source_ck;
alter table playback_item add constraint playback_item_source_ck check (source in ('YOUTUBE', 'UPLOAD', 'SOUNDCLOUD'));
alter table playback_item add column source_url varchar(512);
