# ADR-0036: Track hierarchy and LibraryTrack

- Status: Accepted (2026-11-24)
- Extends [ADR-0035](0035-upload-dissolved-tracks-and-storage.md). Library still owns music and shared storage remains infrastructure.
- Supersedes ADR-0035's upload-only `Track` name, upload table name, lazy bag reconciliation and AFTER_COMMIT bag cleanup.

## Context

An uploaded mp3 was a Track, while a saved SoundCloud song was represented by nullable fields on LibraryItem.
Both are music chosen by a user. Library membership and folder membership need identities separate from the song.
The existing API calls a bag entry an item and those wire names remain fixed.

## Decision

`library.domain.model.track.Track` is a sealed interface implemented by immutable `UploadTrack` and
`SoundCloudTrack` records. Both expose id, owner, title, optional artist, duration, optional artwork and creation time.
UploadTrack retains TrackTitle validation, audio facts, cover, object keys and quota rules. Its validated title
value is `uploadTitle`; the common `title()` accessor returns its string. SoundCloud titles keep the former
unrestricted text contract. UploadTrack's stored cover is accessed through `cover()` rather than an external URL.

SoundCloudTrack is per user, with SoundCloud id, permalink, metadata snapshot, playable and refreshRevision.
Successful metadata refreshes advance the revision; folder edits and unplayable marks do not.
A resave preserves both Track and LibraryTrack identities and original creation times.

`LibraryTrack(LibraryTrackId, MemberId, TrackId, addedAt, memberships)` refers to Track by id only.
`LibraryEntry` is an immutable read snapshot joining LibraryTrack and Track for collection rules and enqueue.
It owns no persisted metadata and is not an aggregate reference on LibraryTrack.
Library/folder/LibraryTrack/membership persistence remains JdbcTemplate and writes only changed rows.
Track persistence alone uses JPA JOINED inheritance: TrackJpaEntity, UploadTrackJpaEntity and SoundCloudTrackJpaEntity.

## Lifecycle and transactions

The user confirmed the existing automatic bag behavior: every uploaded song appears in the bag without a
separate save. Upload insertion now creates its empty LibraryTrack eagerly, after upload flush and before
the write-journal claim, in the same transaction. saveUpload only adds folder memberships.
No Library.MAX_ITEMS check is added to uploads: the former reconciliation also admitted uploads beyond 1000;
SoundCloud saves still count uploads toward that cap. addedAt remains the upload creation time.
Read-time reconciliation is removed.

Upload add/delete takes the collection's library_owner row lock while changing LibraryTracks, after the
existing upload-owner advisory lock. This keeps a collection's JDBC/JPA read snapshot from straddling an
upload commit. Collection operations do not acquire the upload-owner advisory lock, so there is no reverse
lock edge. The journal record → PUT → upload-owner lock → quota recheck → upload insert/flush →
LibraryTrack insert → claim order keeps both rows subject to the same rollback. Object keys, quotas,
cover replacement ordering, storage reference checks, removal queue and failure cleanup stay unchanged.

Deleting an upload removes its parent Track and cascades to LibraryTracks and memberships within the same
transaction. TrackLibraryCleanup and LibraryService.uploadDeleted are removed. Playback still consumes the
renamed UploadTrackDeleted event AFTER_COMMIT and retains its upload-before-channel locking.
Deleting a SoundCloud LibraryTrack deletes its SoundCloudTrack and Track in the same collection transaction;
a SoundCloud song has no separate management lifetime. Saving and refreshing SoundCloud remain atomic with
the bag entry and folder membership changes.

## V36 and data mapping

V36 first renames the former upload table library_tracks to upload_tracks and its surviving metadata.
It creates tracks with common fields and a kind discriminator and copies uploads using their original ids.
Upload-specific facts remain in upload_tracks, whose primary key is also a cascading FK to tracks.
Common owner/title/duration/created columns move to tracks; its owner index replaces the old upload index.

A temporary mapping gives each former SoundCloud library_item a new Track UUID. Metadata, playable and
refresh_revision move without resetting them. soundcloud_tracks duplicates owner_id deliberately:
a composite (id, owner_id) FK verifies it against tracks, and UNIQUE(owner_id, soundcloud_id) enforces per-user
dedupe. Its id is also a cascading FK to tracks.

The new library_tracks table preserves every former item id and addedAt. Upload entries point to the original
upload id; SoundCloud entries use the temporary mapping. Uploads without an old library_item receive a new
LibraryTrack id and the upload creation time, with no memberships. UNIQUE(owner_id, track_id) prevents duplicates.
library_membership.item_id becomes library_track_id, retaining every row and timestamp and changing its FK
to the new table with ON DELETE CASCADE. The old library_item table is dropped.
Flyway remains the only DDL source; Hibernate validates the joined hierarchy.

## Compatibility and account deletion

HTTP paths, request/response JSON, LibraryItem OpenAPI schema and operation names, generated TypeScript,
LIB-/UPL- codes, rate limits, playback identifiers, SoundCloud resolution and object keys stay unchanged.
Existing upload and bag ids remain valid. Bag reads still use live upload titles and covers.

Account deletion is handled AFTER_COMMIT by TrackAccountDeletionCleanup in two ordered phases.
TrackService.deleteAllOf first commits its existing REQUIRES_NEW transaction: upload-owner advisory lock
before library_owner row lock, upload deletion/cascades, object removal queue and UploadTrackDeleted events.
Object removal remains best effort through shared storage; failed removals stay queued.
LibraryAccountDeletion.delete then uses a separate REQUIRES_NEW transaction and the library_owner row lock
to delete SoundCloud parent tracks (cascading their subtype, LibraryTracks and memberships), remaining
LibraryTracks, the entire folder tree and library_owner last. It never takes an upload advisory lock,
so it introduces no reverse lock edge. The phases are separate to preserve upload object/event semantics
and avoid holding collection locks while acquiring upload locks or doing post-commit storage/playback work.

If upload removal fails, collection cleanup does not run. If the second phase fails, its changes roll back;
uploads remain deleted and queued object removals remain durable. The listener logs the failure; as with the
existing cleanup there is no outbox or automatic event retry. Replaying UserDeletedEvent retries both phases:
missing uploads are a no-op, owner locking may recreate the owner row, and collection deletion removes it
again, so partial failure/replay converges without duplicate upload events. Writers are fenced by LibraryAccounts through identity-app (existing HTTP 404 / IDN-005).
Upload add/update check account liveness under the upload advisory lock; replaceCover uses update,
and its existing failure path discards the newly stored cover. Collection lock checks liveness after
INSERT ON CONFLICT and FOR UPDATE; a rejected transaction rolls back its provisional owner row.
Cleanup uses the same insert/row lock without the liveness check, waiting even for an uncommitted
first owner insert. A writer that observes the account before deletion commits holds its lock until
commit, so cleanup waits and deletes its rows; a later writer observes the committed deletion and
rolls back. No upload can commit between phases or after cleanup. Phase two asserts there are no
UPLOAD tracks before deleting anything, preventing silent object leaks if that invariant is violated.
No reverse owner-row-to-upload-advisory lock edge is introduced.
Playback SoundCloud items store the external numeric sourceRef and metadata snapshot, not a library Track
or LibraryTrack id; deleting the saved library data does not remove or change playback items.
Production had no leftover rows when checked on 2026-11-24, so no backfill is required.

## Verification

The V36 migration test starts at V35 with uploads (including an unreconciled upload), both bag sources,
SoundCloud playable=false and refreshRevision=7, nested folders and memberships. It checks preserved ids,
data, timestamps, memberships, removal of library_item and cascading deletion.
Integration startup validates Hibernate. Existing upload failure, quota, playback and library suites remain;
upload rollback assertions also check parent Track and LibraryTrack rows. OpenAPI and web types are
regenerated and compared, and the unchanged library/upload/queue hermetic browser specs are run.
