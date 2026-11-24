package com.jeeklee.loft.library.application.service;

import com.jeeklee.loft.library.application.port.LibraryPlayback;
import com.jeeklee.loft.library.application.port.LibraryPlayback.Target;
import com.jeeklee.loft.library.domain.exception.LibraryErrorCode;
import com.jeeklee.loft.library.domain.model.library.LibraryEntry;
import com.jeeklee.loft.shared.exception.*;
import java.util.*;
import org.springframework.stereotype.Service;

/** No outer transaction: every song commits independently and failures retain request order. */
@Service
public class LibraryBatchEnqueue {
    private static final System.Logger LOG = System.getLogger(LibraryBatchEnqueue.class.getName());
    private final LibraryService library;
    private final LibraryPlayback playback;

    public LibraryBatchEnqueue(LibraryService library, LibraryPlayback playback) {
        this.library = library;
        this.playback = playback;
    }

    public enum Reason {
        DUPLICATE,
        QUEUE_FULL,
        UNPLAYABLE,
        NOT_FOUND,
        UNAVAILABLE,
        FAILED
    }

    public record Added(UUID itemId, LibraryPlayback.Queued queued) {}

    public record Skipped(UUID itemId, Reason reason, String code) {}

    public record Result(List<Added> added, List<Skipped> skipped) {}

    public Result enqueue(UUID owner, boolean admin, String studio, Target target, List<UUID> itemIds) {
        var ids = new LinkedHashSet<>(itemIds);
        if (ids.isEmpty() || ids.size() > 50) throw ExceptionCreator.create(LibraryErrorCode.INVALID_BATCH_SIZE);
        playback.checkBatch(owner, admin, studio, target);
        var added = new ArrayList<Added>();
        var skipped = new ArrayList<Skipped>();
        for (UUID id : ids) {
            try {
                LibraryEntry item = library.forEnqueue(owner, id);
                LibraryPlayback.Queued queued;
                try {
                    queued = playback.enqueueUnlessPresent(owner, admin, studio, item, target);
                } catch (AbstractException e) {
                    if (item.source() == LibraryEntry.Source.SOUNDCLOUD
                            && e.errorCode().getCode().equals("PLY-014"))
                        library.markUnplayable(owner, id, item.refreshRevision());
                    throw e;
                }
                if (queued == null) skipped.add(new Skipped(id, Reason.DUPLICATE, "PLY-016"));
                else added.add(new Added(id, queued));
            } catch (AbstractException e) {
                String code = e.errorCode().getCode();
                Reason reason = reason(code);
                if (reason == Reason.FAILED)
                    LOG.log(
                            e.errorCode().getType().status() >= 500
                                    ? System.Logger.Level.ERROR
                                    : System.Logger.Level.WARNING,
                            "Batch playback failed for item " + id + " (" + code + ")",
                            e);
                skipped.add(new Skipped(id, reason, code));
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Batch playback failed for item " + id, e);
                skipped.add(new Skipped(id, Reason.FAILED, "COM-500"));
            }
        }
        return new Result(List.copyOf(added), List.copyOf(skipped));
    }

    static Reason reason(String code) {
        return switch (code) {
            case "LIB-001", "PLY-013" -> Reason.NOT_FOUND;
            case "LIB-009", "PLY-014" -> Reason.UNPLAYABLE;
            case "PLY-015" -> Reason.UNAVAILABLE;
            case "PLY-004" -> Reason.QUEUE_FULL;
            case "PLY-016" -> Reason.DUPLICATE;
            default -> Reason.FAILED;
        };
    }
}
