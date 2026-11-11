# ADR-0026: Studio designs are studio data, applied by the world actor

- Status: Accepted (M18)
- Date: 2026-11-11

## Context

Studio owners need distinct interiors without arranging individual furniture. The existing studio directory already carries committed studio metadata into the world, which owns room maps and movement. Public studios have no owner and are administered separately. Existing rooms, playback and voice must survive a live design change.

## Decision

1. Store one `StudioDesign` on the studio aggregate: DEFAULT, LISTENING, RECORDING, VINYL or LIVE. Lowercase ids are the REST and protocol values. `DEFAULT` retains map id `studio`; the other ids map to `studio-<id>`. `StudioDesign.mapId()` documents this fixed naming convention; world still chooses and owns maps, and never imports studio-domain.
2. Persist the value with a default and database check. Return and revoke reset it to DEFAULT. Allocation creates a new row and id rather than recycling historical rows, and always starts DEFAULT.
3. An active allocated studio's owner changes its design through `PUT /api/me/studio/design`. The DB-backed admin security chain protects `PUT /api/admin/studios/{id}/design`, limited to PUBLIC studios. Unknown ids use STU-029, the wrong admin studio kind STU-030, and changes less than ten seconds apart STU-031. The cooldown is per studio, in memory, clock-injected, and counts committed changes only. A same-design request succeeds without a save, event or cooldown charge.
4. Publish an after-commit studio event and use the existing directory push to send the world's own string value in `StudioInfo`. Design participates in record equality. No new BC edge is needed. The additive protobuf contract includes `StudioInfo.design` and `StudioRedesigned` at envelope field 200 (M18 block 200–209), a direct seq-zero message containing the room snapshot after relayout.
5. The world actor applies a live switch in one serialized step, retaining the same room state, scope and sequence. It changes the map, clears seats and moves all members, including away members, to the new spawn before sending each connected member a fresh `StudioRedesigned`, then the usual `StudioUpdated`. Empty rooms open with the selected map next time. This behavior is implemented by M18 unit R1; S1 only carries metadata, so until R1 a design-only change yields `StudioUpdated` without a map change.
6. An active performance survives: the performer moves to the new booth target and everyone else to spawn. Stage, talkback and permissions remain; if no reachable booth exists, use the existing stage removal path. Voice, playback, queues, regulars, bans and locks retain the studio id and continue unchanged.

`loft.features.studio-designs` defaulted false before launch. M18 LAUNCH (2026-11-11) sets the application and production compose default true, paired with Docker build `VITE_FEATURE_STUDIO_DESIGNS=true`; dev, e2e and integration tests remain enabled. Actual deployment is a separate release step. Disabling requires matched web/server flags, aligned deploy preflight/server-report/bundle/smoke expectations and rebuilding both images. Rollback alone permits an absent flag in pre-M18 images; present false, empty or invalid values still fail. Keep the additive database column during code rollback. When disabled, both mutation routes are absent and all response and directory projections report default without rewriting the stored value. No redesign message is sent while disabled.

## Consequences

Studio persistence and world room authority remain separate. Directory retries and reconciliation repair missed after-commit delivery using the latest committed state. In-memory cooldowns reset with a server restart, consistent with the single-instance authority. A feature rollback hides stored selections safely; enabling the feature restores them. The design column is migration V22.

## Rejected alternatives

- Free-form furniture placement or colors: outside the requested preset design scope and harder to validate.
- A separate room scope per design or leaving and re-entering: would disrupt room subscriptions, voice, playback and stage continuity.
- A switching ClientMessage: duplicates authenticated REST ownership and administration rules instead of reusing the directory boundary.

## Implementation (R1)

Ruling R17 clarifies stage continuity across maps: relayout replaces the stage's saved return position with the new spawn and retains its saved facing, item and talkback state. Both normal stage end and the no-booth removal path therefore return to a position on the current map, rather than restoring an old-map coordinate that may now be inside a wall. `StudioRedesigned` also repairs the outbound snapshot baseline without invoking the playback baseline callback, so applying a design does not cause a playback push.
