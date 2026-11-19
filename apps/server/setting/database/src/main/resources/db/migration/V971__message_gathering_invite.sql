-- M23 invitations, no cross-BC FK. Existing messages remain TEXT.
alter table message add column kind varchar(24) not null default 'TEXT',
    add column gathering_id varchar(36),
    add constraint message_kind_ck check (kind in ('TEXT', 'GATHERING_INVITE')),
    add constraint message_gathering_ck check ((kind='GATHERING_INVITE') = (gathering_id is not null));
-- Takedown keeps a neutral card, represented by an empty invitation body.
alter table message drop constraint message_body_check;
alter table message add constraint message_body_check check (
    (kind='TEXT' and char_length(body) between 1 and 500) or
    (kind='GATHERING_INVITE' and char_length(body) between 0 and 40));
create unique index message_gathering_conversation_uq on message(gathering_id, conversation_id)
    where kind='GATHERING_INVITE';
-- One per owner -> recipient (the canonical conversation identifies the recipient) per rolling 24 h.
create index message_invitation_cap_idx on message(sender_id, conversation_id, created_at)
    where kind='GATHERING_INVITE';
