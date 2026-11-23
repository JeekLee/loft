# ADR-0024: Social bounded context for friends

- Status: Accepted (2026-11-09, M16 ruling R1)
- Partly superseded by [ADR-0033](0033-social-absorbs-message-and-blocks.md) (social ownership and dependency edges; earlier policy decisions remain in force).

## Context

Friend requests, mutual consent, friendship limits, request privacy and friend settings form one lifecycle. Identity owns account credentials and profiles; moderation owns blocks; studio owns allocated rooms. Presence remains transient world state, accessed only through the runnable realtime adapter.

## Decision

Create social-domain/app/infra/api following ADR-0011, with only `social → identity, studio, moderation`. The calling social application defines member, studio and block ports; its infrastructure implements them against the other contexts' application modules. No BC depends on social. The runnable realtime adapter supplies presence and commit notifications, replacing OFFLINE/no-op defaults, and consumes the typed friend visit authorization port.

Persist requests (including privately DECLINED), canonical unordered friendships and optional settings in three social-owned tables without foreign keys to other contexts. Use a transaction advisory lock for mutations and limit checks, including synchronous block cleanup, to prevent crossed requests and cap races. Public list data remains fresh; only presence is coalesced per viewer for five seconds. Unknown and blocked users share the same SOC-002 error. Declines never notify the requester.

A synchronous UserBlocked listener joins the blocking transaction, making social cleanup atomic with the block. Notifications run after commit and cannot roll back state; failures are logged. Account deletion follows existing AFTER_COMMIT cleanup with a new transaction and idempotent deletes. Request creation rate limiting is a per-user in-memory rolling hour (only new rows consume permits), since the HTTP mechanism counts idempotent attempts and uses a common error code. Expired windows and presence entries are pruned on use.

Historical pre-launch decision (M16 final fix wave): keep REST controllers behind loft.features.friends (default false), enable dev/e2e/integration profiles and defer production launch to the milestone launch commit.

## Consequences

Rules and persistence have one owner and world remains unaware of social. Four modules and three port adapters add wiring, checked by Gradle and ArchUnit. The advisory lock serializes social writes across users; this deliberately favors consistency at current single-instance scale, with no lock during presence reads. In-memory rate windows reset on restart. Failed account cleanup has the same operational limitation as existing after-commit cleanup; stale IDs are never reused.

## Alternatives

- Identity: would mix consensual relationships and presence policy into account lifecycle and authentication.
- Moderation: blocks and reports are unilateral safety operations; friendship is a separate mutual consent lifecycle.
- World: would couple durable social data to ephemeral actor state and make offline friends awkward.

## M16 launch (2026-11-09)

Launched configuration: `application.yml` defaults `loft.features.friends` to `${LOFT_FEATURES_FRIENDS:true}`; `infra/compose.prod.yml` passes the matched default true. The production web Dockerfile sets `VITE_FEATURE_FRIENDS=true` before building (strict true parsing remains). Dev/e2e/IT stay enabled and explicit flag-off tests remain. Disabling requires a coordinated web/server code change, rebuilding both images and updating deploy preflight, server reporting, emitted-bundle and smoke expectations; a server-only false override is rejected. Rollback permits only an absent friends entry in pre-M16 server environments/bundles, never a present false, empty or malformed value. This launch commit prepares production enablement; deployment remains a separate release action.
