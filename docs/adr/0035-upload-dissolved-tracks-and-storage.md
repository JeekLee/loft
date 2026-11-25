# ADR-0035: Upload dissolved — tracks to library, storage to shared

- Status: Accepted (2026-11-23)
- Follow-up: [ADR-0036](0036-track-hierarchy-and-library-track.md) supersedes the upload-only Track name, upload table name, lazy reconciliation and AFTER_COMMIT bag cleanup below.
- Extends [ADR-0011](0011-per-bc-modules-connectors-pattern.md) and the partnership pattern in [ADR-0034](0034-studio-absorbs-gathering.md).

## Context

Upload combined a user's music with a technical object-storage capability. Library already owns that user's
bag, songs and folders; studio also stores images. Keeping a separate upload BC required library to translate
its own music through `LibraryUploads`/`UploadLibrary` and made studio depend on an unrelated music boundary.

## Decision

Remove the four upload modules. The server now has 10 modular BCs plus the admin use-case package.
Library owns `domain.model.track.Track`, `TrackId`, `TrackTitle`, `Cover`, `CoverFormat`, `AudioFacts`,
`StorageQuota` and `TrackLimits`. `TrackService` and `TrackQueries` retain the former upload use cases;
the mp3 probe, persistence and account-deletion cleanup move with them. `TrackErrorCode` retains UPL wire codes.

Object storage is shared infrastructure, extracted in PR A as `:shared:setting:storage`: local/OCI objects, signed
reads, small images, write journal, removal queue and sweeper. Only BC infra and the runnable composition root
may depend on it. Library-app defines `TrackFiles`, `TrackFileException`, `TrackReadUrl`, `TrackWriteJournal`
and `TrackObjectRemovals`; library-infra's `StorageTrack*` adapters translate to the shared implementations.
`TrackStoredObjectReferences` protects live track keys using key-to-track lookup and `objectKeys().contains`.
Studio uses shared `ImageObjects` directly through its own infra adapter.

Library calls `TrackQueries` directly for bag reconciliation; the upload bridge disappears. `TrackDeleted`
is published in the same deletion transaction as before. `TrackLibraryCleanup` remains AFTER_COMMIT with
fallbackExecution=true and calls the existing REQUIRES_NEW bag cleanup. Moving this into the deletion
transaction would change failure/commit behavior, so its timing is deliberately preserved. Account deletion
still consumes `UserDeletedEvent` AFTER_COMMIT and deletes all tracks using independent write transactions.

Playback's `LibraryTrackLookup`, `LibraryMediaUrls` and `LibraryQueueCleanup` call library-app and consume
`TrackDeleted` AFTER_COMMIT. Playback retains its own `UploadId` value and upload-specific ports. The existing
library-infra → playback-app edge and new playback-infra → library-app edge form a BC partnership: each caller
owns its ports. Neither app depends on the other app or infra, so Gradle modules remain acyclic. Track queries,
services and cleanup do not inject library's playback adapter; the Spring bean graph also remains acyclic.

## Transactions and compatibility

Preserve the exact write order: journal record in an independent transaction → object PUT → lockOwner →
quota recheck → add/flush → claim. Cover replacement claims only after update and old-object removal enqueue.
Missing claims still raise UPL-008. Owner advisory locks retain `UPL\1` (0x55504C01) and owner hash; playback's
upload-before-channel lock order also stays. Failure cleanup, removal retries, one-hour orphan grace and
100-key SKIP LOCKED reconciliation are unchanged.

V34 belongs to PR A and renames only the storage tables. V35 renames `uploads` to `library_tracks` and its
remaining constraints/indexes, preserving all rows and columns. It does not touch storage tables or V34.

Keep HTTP paths, JSON, rate limits and keys, OpenAPI schema/operation names, `UploadApi` and request/response
names, UPL-001…008 (005 retired), configuration `loft.storage.*` and `loft.upload.removal-sweep-interval`,
environment variables and object prefixes (`uploads/`, `covers/`, `door-photos/`). UPL is an explicit fixed
wire-prefix exception to library's usual LIB prefix, like MSG/MOD/GTH after earlier ownership moves.
The local signed-read endpoint remains permitAll, supports Range 206, and stays outside OpenAPI.
No web source or generated TypeScript contract changes are intended; regenerate and compare against PR A.

## Consequences

The music model and bag live in one BC. Shared storage has no music dependency; its reference SPI keeps
deletion policy with library. Two-way BC partnerships require keeping calls at infra → app boundaries and
checking Spring startup through integration tests. Deploy the stacked storage and Track changes together;
no production migration or deployment is part of these refactoring PRs.


## Shared layout update (2026-11-25)

[ADR-0043](0043-shared-layout-setting-vs-support.md) places storage in `:shared:setting:storage`
and advisory-lock implementation in `:shared:support:concurrency`. Kernel declarations and all behavior stay unchanged.
