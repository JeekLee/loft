package com.jeeklee.loft.library.api;

import com.jeeklee.loft.library.api.LibraryRequests.*;
import com.jeeklee.loft.library.api.LibraryResponses.*;
import com.jeeklee.loft.library.application.port.LibraryPlayback;
import com.jeeklee.loft.library.application.service.*;
import com.jeeklee.loft.library.domain.model.Library;
import com.jeeklee.loft.shared.exception.*;
import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@LibraryFeature
public class LibraryController implements LibraryApi {
    private final LibraryService library;
    private final LibraryPlayback playback;
    private final LibraryEnqueue enqueue;
    private final HttpServletRequest request;

    public LibraryController(
            LibraryService library, LibraryPlayback playback, LibraryEnqueue enqueue, HttpServletRequest request) {
        this.library = library;
        this.playback = playback;
        this.enqueue = enqueue;
        this.request = request;
    }

    private UUID owner() {
        Principal principal = request.getUserPrincipal();
        if (principal == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        try {
            return UUID.fromString(principal.getName());
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        }
    }

    @Override
    public Bag get() {
        return Bag.of(library.get(owner()));
    }

    @Override
    public ResponseEntity<Folder> create(FolderCreate body) {
        return ResponseEntity.status(201).body(Folder.of(library.createFolder(owner(), body.name(), body.parentId())));
    }

    @Override
    public Folder rename(UUID id, FolderRename body) {
        return Folder.of(library.rename(owner(), id, body.name()));
    }

    @Override
    public Folder move(UUID id, FolderMove body) {
        return Folder.of(library.move(owner(), id, body.parentId()));
    }

    @Override
    public void deleteFolder(UUID id) {
        library.deleteFolder(owner(), id);
    }

    @Override
    public Resolved resolve(Resolve body) {
        return Resolved.of(playback.resolve(body.input()));
    }

    @Override
    public ResponseEntity<Item> soundcloud(SoundCloudSave body) {
        Library.duration(body.durationMs());
        var track = playback.resolve(body.url());
        var saved = library.saveSoundCloud(owner(), track, body.durationMs(), body.folderIds());
        return ResponseEntity.status(saved.created() ? 201 : 200).body(Item.of(saved.item()));
    }

    @Override
    public Item upload(UploadSave body) {
        return Item.of(library.saveUpload(owner(), body.uploadId(), body.folderIds()));
    }

    @Override
    public Item folders(UUID id, Folders body) {
        return Item.of(library.folders(owner(), id, body.folderIds()));
    }

    @Override
    public void removeMembership(UUID id, UUID folderId) {
        library.removeMembership(owner(), id, folderId);
    }

    @Override
    public void deleteItem(UUID id) {
        library.deleteItem(owner(), id);
    }

    @Override
    public ResponseEntity<Queued> enqueue(UUID id, Enqueue body) {
        return ResponseEntity.status(201)
                .body(Queued.of(enqueue.enqueue(
                        owner(),
                        request.isUserInRole("ADMIN"),
                        body.studioId(),
                        id,
                        Boolean.TRUE.equals(body.perform()))));
    }
}
