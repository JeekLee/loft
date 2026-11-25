package com.jeeklee.loft.track.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.track.api.api.LibraryApi;
import com.jeeklee.loft.track.api.request.LibraryRequests.*;
import com.jeeklee.loft.track.api.response.LibraryResponses.*;
import com.jeeklee.loft.track.application.port.TrackPlayback;
import com.jeeklee.loft.track.application.service.*;
import com.jeeklee.loft.track.domain.model.library.Library;
import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class LibraryController implements LibraryApi {
    private final LibraryService libraryService;
    private final TrackPlayback trackPlayback;
    private final LibraryEnqueue libraryEnqueue;
    private final HttpServletRequest httpServletRequest;

    private UUID owner() {
        Principal principal = httpServletRequest.getUserPrincipal();
        if (principal == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        try {
            return UUID.fromString(principal.getName());
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        }
    }

    @Override
    public Bag get() {
        return Bag.of(libraryService.get(owner()));
    }

    @Override
    public ResponseEntity<Folder> create(FolderCreate body) {
        return ResponseEntity.status(201)
                .body(Folder.of(libraryService.createFolder(owner(), body.name(), body.parentId())));
    }

    @Override
    public Folder rename(UUID id, FolderRename body) {
        return Folder.of(libraryService.rename(owner(), id, body.name()));
    }

    @Override
    public Folder move(UUID id, FolderMove body) {
        return Folder.of(libraryService.move(owner(), id, body.parentId()));
    }

    @Override
    public void deleteFolder(UUID id) {
        libraryService.deleteFolder(owner(), id);
    }

    @Override
    public Resolved resolve(Resolve body) {
        return Resolved.of(trackPlayback.resolve(body.input()));
    }

    @Override
    public ResponseEntity<Item> soundcloud(SoundCloudSave body) {
        Library.duration(body.durationMs());
        var track = trackPlayback.resolve(body.url());
        var saved = libraryService.saveSoundCloud(owner(), track, body.durationMs(), body.folderIds());
        return ResponseEntity.status(saved.created() ? 201 : 200).body(Item.of(saved.item()));
    }

    @Override
    public Item upload(UploadSave body) {
        return Item.of(libraryService.saveUpload(owner(), body.uploadId(), body.folderIds()));
    }

    @Override
    public Item folders(UUID id, Folders body) {
        return Item.of(libraryService.folders(owner(), id, body.folderIds()));
    }

    @Override
    public void removeMembership(UUID id, UUID folderId) {
        libraryService.removeMembership(owner(), id, folderId);
    }

    @Override
    public void deleteItem(UUID id) {
        libraryService.deleteItem(owner(), id);
    }

    @Override
    public ResponseEntity<Queued> enqueue(UUID id, Enqueue body) {
        return ResponseEntity.status(201)
                .body(Queued.of(libraryEnqueue.enqueue(
                        owner(),
                        httpServletRequest.isUserInRole("ADMIN"),
                        body.studioId(),
                        id,
                        Boolean.TRUE.equals(body.perform()))));
    }
}
