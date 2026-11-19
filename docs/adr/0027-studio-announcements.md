# ADR-0027: Studio announcements use REST content and directory revisions

- Status: Accepted (M19)
- Date: 2026-11-11

## Context

Owners need plain-text notices with Korean calendar publication dates. Studio already owns allocation, ownership, public rooms and their lifecycle. Announcement content must remain private to the room audience, and reconnecting clients must discover changes without a new realtime protocol.

## Decision

Studio owns the immutable `StudioAnnouncement` aggregate and its title/body values. The code name avoids the existing allocation-result `StudioNotice`. Titles contain 1–40 code points on one line; bodies contain 0–300 with LF only. Both use the existing NFC/strip/code-point text rules; CRLF is normalized to LF. HTML is not interpreted.

The only date conversion is `AnnouncementDates`, using `Asia/Seoul`. A start date becomes midnight KST as a UTC instant; an inclusive end date becomes midnight KST of the following day, exclusive. Takedown overrides scheduled/active state. Otherwise the current instant determines SCHEDULED, ACTIVE or ENDED. Dates on REST are Korean `YYYY-MM-DD`; transition and ended instants are UTC.

An active allocated owner manages their studio anywhere. DB-backed admins create/edit/repost only on PUBLIC studios, but may read and take down any studio. Visitor reads allow the owner anywhere, room members, and admins for PUBLIC studios. The admin studio list exposes `announcementCount` for active plus scheduled notices (zero while the flag is off), allowing a read/takedown-only moderation entry for allocated studios; the public summary endpoint separately reports active-only counts. `StudioAnnouncementAudience` is wired in the realtime composition root to the same world `AudienceDirectory.spaceOf` published copy used by playlist reads. Studio acquires no new BC dependency.

Every create/edit/repost/takedown locks the studio row FOR UPDATE, rechecks ownership/kind and counts non-ended announcements under that lock. Domain checks limit them to ten, including at most one pinned and one open-ended item. Periods are at most thirty inclusive days; start is no later than KST today + sixty days; creates and period changes cannot have an end before KST today. Client versions reject stale edits with STU-039. Reposting uses PUT, clears takedown and increments the same version used by client dismissal keys.

User mutations increment `studio.announcements_revision` in the same transaction and publish `StudioAnnouncementsChanged`. Existing AFTER_COMMIT `StudioEventRelay` serially re-reads the directory, retries and reconciles as before. World carries the revision in `StudioInfo.announcements_revision`, additive uint64 field 9, in room `StudioUpdated` and snapshots. Revision-only changes do not relayout members or publish corridor slot changes. REST returns active content and the next scheduled start/active end in `nextChangeAt`; clients refetch then and when the revision changes. No server actor publication timer is needed.

Dismissal is exclusively client storage keyed by announcement id and version; the server stores no read/dismiss state. Management reads retain ended notices for thirty days. A daily 04:00 KST job delegates to a clock-injected application cleanup and removes notices ended strictly more than thirty days ago. These rows are already invisible, so purge takes no studio row lock, changes no revision and publishes no event. Each native DELETE selects at most 500 announcement IDs, orders by ID and rechecks the expiry predicate on the deleted row, protecting a candidate concurrently reposted between selection and deletion. A TransactionTemplate with REQUIRES_NEW commits each batch before the next starts; there is no outer traversal transaction. Each run stops after a partial batch or 200 batches (at most 100,000 deletions) and logs the total removed; a remaining backlog is handled by later daily runs. Return/revoke delete notices within the allocation transaction; owner deletion already calls return BEFORE_COMMIT. Allocation always creates a new studio id and therefore starts empty.

M19 launched in code on the merge date, 2026-11-11; deployment is recorded separately. `loft.features.studio-notices` now defaults true (`LOFT_FEATURES_STUDIO_NOTICES`), paired with the production image’s `VITE_FEATURE_STUDIO_NOTICES=true`; dev/e2e/IT remain enabled. Explicit false remains the application escape hatch; production disabling requires paired web/server changes and an image rebuild. Deploy rejects explicit false/empty/invalid overrides; rollback tolerates only absent notices flags in pre-M19 images. Off, routes are absent and directory revisions project zero even if stored data exists. Lifecycle/retention cleanup remains available independently of the feature.

## Alternatives

- Embedding content in snapshots would disclose scheduled/private content across an unnecessarily broad protocol and increase reconnect payloads.
- A new push message duplicates the existing ordered studio directory route and needs an extra reconnect repair path.
- Actor timers add server scheduling state; `nextChangeAt` allows date boundaries without publishing content or introducing new world ownership.
- Counting without a studio lock cannot enforce the ten/pin/open-ended limits under concurrent requests.

## Consequences

Migration `V23__studio_announcement.sql` adds one table, read/retention indexes, same-BC cascading FK and the revision column. No BC edge changes. Lifecycle deletion increments the revision and publishes a change when it removes rows and the feature is enabled; flag-off cleanup never increments revisions. Purging already-invisible retention history never changes revisions or publishes events, independent of the feature flag. The existing relay remains eventually consistent after commit; REST uses a repeatable-read snapshot for matching items and revision.

M23: see ADR-0032 이젤 for announcement visibility at allocated studio doors.
