# ADR-0025: Studio default playlist in one playback channel

- Status: Accepted (2026-11-11, M17 R1/R2)

## Context

An occupied studio should keep playing the owner's default songs when its queue is empty. Adding a queue song must let the current default song finish; after the queue drains, the playlist resumes after its last started song. That position must survive an empty room and a server restart. Public studios use the same behavior with an administrator managing their songs.

## Decision

Keep one `studio:<id>` channel, one lock, and one Timeline. Each stored item has a `QUEUE` or `PLAYLIST` lane, defaulting to QUEUE for existing callers and rows. Queue items take priority at song boundaries and are deleted when finished; default playlist items remain and loop. The hall's existing PLAYLIST channel kind is unchanged.

Persist the last **started** default playlist item's ID and position on `playback_channel`, in the transaction that starts it. Queue songs never advance this cursor. After a restart or re-entry, start the following playlist song; if the cursor item was removed, choose the first item positioned after it, wrapping when necessary. Reorders update the cursor position without interrupting playback.

The default lane has 50 songs including the playing song, source uniqueness, and no perform. Allocated owners and public-studio administrators manage and skip default songs from anywhere; queue permissions do not apply. Upload deletion removes matching items from both lanes. Studio return/revoke and owner account deletion close the channel; a reallocated slot receives a fresh studio ID and empty channel.

Before launch, `loft.features.studio-playlist` defaulted to false to keep production unchanged during implementation. The M17 launch commit (2026-11-11) defaults `${LOFT_FEATURES_STUDIO_PLAYLIST:true}` and production compose to true, paired with `VITE_FEATURE_STUDIO_PLAYLIST=true` in the web Dockerfile. Development, e2e, Vitest and integration tests also enable it; actual deployment follows the separate release procedure.

Explicit false remains supported: disabled endpoints are absent, fallback stays off, and additive state fields remain empty. Disabling requires matched server/web builds and aligned deploy preflight, running-container flag report, emitted-bundle check and smoke expectations. Ordinary deploys require explicit true in the running container; rollback to pre-M17 images tolerates an absent flag only, never present false, empty or invalid values.

## Consequences

The existing audience, clock, version, media route, and client channel binding stay shared. Each default song start adds one cursor write; storage failure prevents the timeline from advancing. A restart intentionally skips the song that had already started, rather than replaying it. Cursor positions must follow moves, and queue caps must exclude the playlist lane. The partial source index and perform check defend persisted playlist invariants.

## Rejected alternatives

- Two channels plus a scheduler bridge: introduces two timelines, competing handovers and a second audience to coordinate.
- In-memory-only cursor: restarts would return to song one and violate the resume-after-last-started rule.
