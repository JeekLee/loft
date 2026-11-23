# ADR-0034: Studio absorbs gathering as StudioEvent

- Status: Accepted (2026-11-23)
- Supersedes the gathering ownership and hall-event decisions in [ADR-0032](0032-studio-gatherings.md).
- Extends [ADR-0033](0033-social-absorbs-message-and-blocks.md); references ADR-0003 and ADR-0011.

## Context

Studio owns a room's allocation, entry rules, appearance and announcements. Its event schedule belongs to the
same scope: an owner manages their active studio and an administrator manages the public studios. Hall events
had only partial support (no event visit or neon), and hall-wide announcements already belong to bulletin.
Hall events are removed without replacement (PR1, V32).

## Decision

Move gathering's aggregate into `studio.domain.model.event` as `StudioEvent`, with `StudioEvent*` ids, values,
services, ports, persistence adapters and API entry points in the existing four studio modules. Delete the four
gathering modules. There are 11 modular BCs plus the non-modular admin package (12 BC packages).

Use studio's `StudioId`, `MemberId` and `StudioQueries` directly; remove `GatheringVenues` and
`StudioGatheringVenues`. Public venue ids come from studio's active public directory, rather than literals in
event services. Replace `GatheringMembers` / `IdentityGatheringMembers` with `StudioMembers.onboarded` and the
existing identity adapter, preserving the event onboarding requirement and the existing `exists` semantics.

Studio and social deliberately form a partnership. Studio-app defines friends, invitation send (delivered
count) and invitation redaction ports. Studio-infra implements them through social-app; social-infra continues
using its own ports over studio-app for room metadata. The module graph remains acyclic because neither app
depends on the other app or either infrastructure module. A permitted BC cycle does not authorize a Spring
bean cycle; application startup and integration tests verify the concrete bean graph.

## Transactions and persistence

Keep all transaction boundaries, propagation, event timing and lock keys/order. In particular the
`gathering:` advisory lock namespace remains unchanged: client lock, owner lock, then venue lock for owner
create; owner deletion sorts venue keys. Creation commits before synchronous invitation fan-out, each
recipient keeps its independent transaction, and invited-count finalization closes the TAKEDOWN race.
TAKEDOWN redacts social messages in the same transaction, with notification redaction BEFORE_COMMIT and
realtime push AFTER_COMMIT. Changes remain best-effort, coalesced seq-0 hints with no outbox.

V33 renames `gathering` to `studio_event`, all its constraint names (including generated checks and primary
key) and its indexes to `studio_event_*`. No data transformation is necessary; rename preserves any rows.
Social's message table, kind, invitation indexes and constraints remain unchanged, with no cross-BC FK.

## Kept external contracts

The established wire vocabulary is an explicit naming exception, like social's MSG-/MOD- codes:

- HTTP `/api/gatherings…`, `/api/studios/{studioId}/gatherings…`, `/api/me/studio/gatherings…`,
  `/api/admin/gatherings…`, `/api/admin/studios/{studioId}/gatherings…` and the e2e gathering-clock path.
- OpenAPI schema names, tags, operation ids and JSON properties; API schemas keep their explicit names.
- Protobuf `VisitGatheringStudio`, `GatheringsChanged`, field names and numeric tags.
- `GTH-001`–`GTH-016`, `studio-events` / `studio-neon` / `messages` feature flags and rate-limit keys.
- Message kind `GATHERING_INVITE`, JSON/protobuf `gatheringId` / `gathering_id` and `message.gathering_id`.

Generated OpenAPI must match PR1 except possible tag ordering, and generated web types must be byte-identical.
No web behavior or source change is part of this refactor. Historical Flyway migrations remain immutable.

## ADR-0035 후속 (2026-11-23)

[ADR-0035](0035-upload-dissolved-tracks-and-storage.md)는 upload BC를 제거한다. 현재 10개 모듈 BC + admin이며 곡은 library Track, 객체 저장소는 shared:storage 소유다. library ↔ playback도 infra → 상대 app의 파트너십을 사용하며 Gradle 모듈·Spring bean 그래프는 비순환이다.
