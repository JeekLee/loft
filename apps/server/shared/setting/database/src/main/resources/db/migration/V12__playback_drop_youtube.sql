-- M9: link sources are SoundCloud only. The server restarts on deploy; timelines are memory only.
delete from playback_item where source = 'YOUTUBE';

-- Position uniqueness is initially deferred; compact each channel in its existing order.
with ordered as (
    select id, row_number() over (partition by channel_id order by position) - 1 as dense_position
    from playback_item
)
update playback_item item set position = ordered.dense_position
from ordered where item.id = ordered.id;

alter table playback_item drop constraint playback_item_source_ck;
alter table playback_item add constraint playback_item_source_ck check (source in ('SOUNDCLOUD', 'UPLOAD'));
drop table hall_playlist_seed_receipts;
drop table hall_playlist_seeds;
