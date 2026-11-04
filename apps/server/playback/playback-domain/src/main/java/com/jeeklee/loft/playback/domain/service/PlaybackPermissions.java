package com.jeeklee.loft.playback.domain.service;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.QueueItem;
import com.jeeklee.loft.playback.domain.model.StudioKindView;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Who may change a studio's queue (spec §4.2.1, rulings R14, R15). The one place these rules live; the web shows
 * buttons from the same table.
 *
 * <ul>
 *   <li>Add: anyone inside the studio ({@code PLY-005} outside).
 *   <li>Remove and skip (same rights, R15): your own item from anywhere; an admin on a public studio from anywhere
 *       (the admin screen); otherwise you must be inside ({@code PLY-005}); inside a public studio only the adder
 *       ({@code PLY-006} for someone else's item), inside an allocated studio anyone.
 *   <li>Move: as remove, except that your own item too needs you inside.
 *   <li>Delay: the owner of an allocated studio; the admins for a public studio ({@code PLY-006}). The hall's
 *       playlist and delay are the admins' (checked by its service).
 * </ul>
 */
public final class PlaybackPermissions {

    /** A change to an existing item. */
    public enum Action {
        REMOVE,
        MOVE,
        SKIP
    }

    private PlaybackPermissions() {}

    /** Whether {@code actor} may {@code action} {@code item}. */
    public static boolean canModify(
            Action action,
            StudioKindView kind,
            MemberId actor,
            QueueItem item,
            boolean actorInside,
            boolean actorIsAdmin) {
        return refusal(action, kind, actor, item, actorInside, actorIsAdmin).isEmpty();
    }

    /** {@link #canModify}, throwing the matching {@code PLY-005}/{@code PLY-006} when not. */
    public static void checkModify(
            Action action,
            StudioKindView kind,
            MemberId actor,
            QueueItem item,
            boolean actorInside,
            boolean actorIsAdmin) {
        Optional<PlaybackErrorCode> refusal = refusal(action, kind, actor, item, actorInside, actorIsAdmin);
        if (refusal.isPresent()) {
            throw ExceptionCreator.create(refusal.get());
        }
    }

    /** Adding needs the actor inside ({@code PLY-005}). */
    public static void checkAdd(boolean actorInside) {
        if (!actorInside) {
            throw ExceptionCreator.create(PlaybackErrorCode.NOT_INSIDE);
        }
    }

    /** Changing a studio's delay ({@code PLY-006} when not allowed). */
    public static void checkDelay(StudioKindView kind, MemberId actor, @Nullable MemberId owner, boolean actorIsAdmin) {
        boolean allowed = kind == StudioKindView.ALLOCATED ? actor.equals(owner) : actorIsAdmin;
        if (!allowed) {
            throw ExceptionCreator.create(PlaybackErrorCode.NOT_ALLOWED);
        }
    }

    private static Optional<PlaybackErrorCode> refusal(
            Action action,
            StudioKindView kind,
            MemberId actor,
            QueueItem item,
            boolean actorInside,
            boolean actorIsAdmin) {
        boolean own = item.addedBy(actor);
        if (own && action != Action.MOVE) {
            return Optional.empty();
        }
        if (actorIsAdmin && kind == StudioKindView.PUBLIC) {
            return Optional.empty();
        }
        if (!actorInside) {
            return Optional.of(PlaybackErrorCode.NOT_INSIDE);
        }
        if (kind == StudioKindView.ALLOCATED || own) {
            return Optional.empty();
        }
        return Optional.of(PlaybackErrorCode.NOT_ALLOWED);
    }
}
