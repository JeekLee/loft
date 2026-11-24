# ADR-0039: Track bounded context (renamed from library)

## Status

Accepted — 2026-11-24.

## Context

The context owns Track: uploaded files, covers, storage quota and SoundCloud metadata.
Library is one aggregate within it, representing a user's collection and folder membership.
Playback depends on track lookups, media URLs and UploadTrackDeleted rather than on the collection.
The old context name obscured this distinction.

## Decision

Rename the bounded context to `track`. Move `contexts/library/library-{domain,app,api,infra}`
to `contexts/track/track-{domain,app,api,infra}`, with matching Gradle project paths and
`com.jeeklee.loft.track` packages. Domain packages `track.domain.model.track` and
`track.domain.model.library` deliberately distinguish the two concepts.

Rename BC-wide ports and adapters: LibraryAccounts → TrackAccounts, LibraryPlayback →
TrackPlayback, LibraryAccountDeletion → TrackAccountDeletion, LibraryJpaConfig → TrackJpaConfig,
IdentityLibraryAccounts → IdentityTrackAccounts and PlaybackLibrary → PlaybackTrack.
Playback's `external.library` becomes `external.track`; LibraryMediaUrls → TrackMediaUrls,
LibraryTrackLookup → TrackLookupAdapter and LibraryQueueCleanup → TrackQueueCleanup.
The lookup adapter explicitly names its adapter role; PlaybackTrack follows the existing
counterpart-prefix convention for the implementation of TrackPlayback.

Keep the Library aggregate, LibraryFolder, LibraryTrack, LibraryTrackId, LibraryEntry,
LibraryService, LibraryView, LibraryEnqueue, LibraryBatchEnqueue, LibraryRepository and
its implementation, Library JPA mappings/repositories, LibraryEntityMapper, Library API
types/controllers and LibraryErrorCode. These names describe the collection, not its context.

## Consequences

This is a source/module rename only. HTTP paths including `/api/library` and `/api/uploads`,
JSON, OpenAPI operations/tags/schema names, generated TypeScript, LIB-/UPL- errors,
rate-limit keys, database schema and migration history/checksums, protobuf, event behavior,
transaction boundaries and production configuration remain unchanged. No migration is added.
Log message text is unchanged. Logger categories follow the new package and class names
(`com.jeeklee.loft.track..`); no configuration, filter or alert references the old categories. Older ADRs retain their historical naming;
this decision and the living context map and naming guide define the current names.
