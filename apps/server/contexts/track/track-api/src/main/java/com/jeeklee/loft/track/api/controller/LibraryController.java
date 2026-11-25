package com.jeeklee.loft.track.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.track.api.api.LibraryApi;
import com.jeeklee.loft.track.api.request.LibraryRequests.*;
import com.jeeklee.loft.track.api.response.LibraryResponses.*;
import com.jeeklee.loft.track.application.port.TrackPlayback;
import com.jeeklee.loft.track.application.service.*;
import com.jeeklee.loft.track.domain.model.library.Library;
import jakarta.servlet.http.HttpServletRequest;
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

    private UUID owner(String callerId) {
        try {
            return UUID.fromString(callerId);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        }
    }

    @Override
    public Bag get(@CurrentUserId String callerId) {
        return Bag.of(libraryService.get(owner(callerId)));
    }

    @Override
    public ResponseEntity<Folder> create(@CurrentUserId String callerId, FolderCreate body) {
        return ResponseEntity.status(201)
                .body(Folder.of(libraryService.createFolder(owner(callerId), body.name(), body.parentId())));
    }

    @Override
    public Folder rename(@CurrentUserId String callerId, UUID id, FolderRename body) {
        return Folder.of(libraryService.rename(owner(callerId), id, body.name()));
    }

    @Override
    public Folder move(@CurrentUserId String callerId, UUID id, FolderMove body) {
        return Folder.of(libraryService.move(owner(callerId), id, body.parentId()));
    }

    @Override
    public void deleteFolder(@CurrentUserId String callerId, UUID id) {
        libraryService.deleteFolder(owner(callerId), id);
    }

    @Override
    public Resolved resolve(@CurrentUserId String callerId, Resolve body) {
        return Resolved.of(trackPlayback.resolve(body.input()));
    }

    @Override
    public ResponseEntity<Item> soundcloud(@CurrentUserId String callerId, SoundCloudSave body) {
        Library.duration(body.durationMs());
        var track = trackPlayback.resolve(body.url());
        var saved = libraryService.saveSoundCloud(owner(callerId), track, body.durationMs(), body.folderIds());
        return ResponseEntity.status(saved.created() ? 201 : 200).body(Item.of(saved.item()));
    }

    @Override
    public Item upload(@CurrentUserId String callerId, UploadSave body) {
        return Item.of(libraryService.saveUpload(owner(callerId), body.uploadId(), body.folderIds()));
    }

    @Override
    public Item folders(@CurrentUserId String callerId, UUID id, Folders body) {
        return Item.of(libraryService.folders(owner(callerId), id, body.folderIds()));
    }

    @Override
    public void removeMembership(@CurrentUserId String callerId, UUID id, UUID folderId) {
        libraryService.removeMembership(owner(callerId), id, folderId);
    }

    @Override
    public void deleteItem(@CurrentUserId String callerId, UUID id) {
        libraryService.deleteItem(owner(callerId), id);
    }

    @Override
    public ResponseEntity<Queued> enqueue(@CurrentUserId String callerId, UUID id, Enqueue body) {
        return ResponseEntity.status(201)
                .body(Queued.of(libraryEnqueue.enqueue(
                        owner(callerId),
                        httpServletRequest.isUserInRole("ADMIN"),
                        body.studioId(),
                        id,
                        Boolean.TRUE.equals(body.perform()))));
    }
}
