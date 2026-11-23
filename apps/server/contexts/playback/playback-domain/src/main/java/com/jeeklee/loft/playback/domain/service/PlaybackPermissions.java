package com.jeeklee.loft.playback.domain.service;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.QueuePolicy;
import com.jeeklee.loft.playback.domain.model.common.StudioKindView;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Who may change a studio's queue (spec §4.2.1, rulings R14, R15). The one place these rules live; the web shows
 * buttons from the same table.
 *
 * <table>
 * <caption>Queue permission table (outside refusals PLY-005, other refusals PLY-006)</caption>
 * <tr><th>Studio / policy</th><th>Remove or skip own</th><th>Remove or skip other's</th><th>Move any</th></tr>
 * <tr><td>Public (unchanged)</td><td>Adder anywhere</td><td>Admin anywhere</td><td>Adder inside, admin anywhere</td></tr>
 * <tr><td>Allocated / ANYONE (default)</td><td>Adder anywhere</td><td>Anyone inside</td><td>Anyone inside</td></tr>
 * <tr><td>Allocated / OWNER_AND_REGULARS</td><td>Adder anywhere</td><td>Owner or regular inside</td><td>Owner or regular inside</td></tr>
 * </table>
 *
 * <p>Add requires anyone inside (PLY-005 outside). Queue policy requires the allocated studio owner, from
 * anywhere (PLY-006 otherwise; public studios refused). Delay requires the allocated studio owner or a public
 * studio admin, from anywhere (PLY-006 otherwise). Hall playlist and delay remain admin-only in their service.
 *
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
        return canModify(action, kind, actor, item, actorInside, actorIsAdmin, QueuePolicy.ANYONE, false);
    }

    /** {@link #canModify}, throwing the matching {@code PLY-005}/{@code PLY-006} when not. */
    public static void checkModify(
            Action action,
            StudioKindView kind,
            MemberId actor,
            QueueItem item,
            boolean actorInside,
            boolean actorIsAdmin) {
        checkModify(action, kind, actor, item, actorInside, actorIsAdmin, QueuePolicy.ANYONE, false);
    }

    public static boolean canModify(
            Action action,
            StudioKindView kind,
            MemberId actor,
            QueueItem item,
            boolean actorInside,
            boolean actorIsAdmin,
            QueuePolicy policy,
            boolean ownerOrRegular) {
        return refusal(action, kind, actor, item, actorInside, actorIsAdmin, policy, ownerOrRegular)
                .isEmpty();
    }

    public static void checkModify(
            Action action,
            StudioKindView kind,
            MemberId actor,
            QueueItem item,
            boolean actorInside,
            boolean actorIsAdmin,
            QueuePolicy policy,
            boolean ownerOrRegular) {
        Optional<PlaybackErrorCode> refusal =
                refusal(action, kind, actor, item, actorInside, actorIsAdmin, policy, ownerOrRegular);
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

    /** Default playlist rights never inherit queue policy or the own-item exception. */
    public static void checkPlaylist(StudioKindView kind, MemberId actor, @Nullable MemberId owner, boolean admin) {
        checkDelay(kind, actor, owner, admin);
    }

    public static void checkQueuePolicy(StudioKindView kind, MemberId actor, @Nullable MemberId owner) {
        if (kind != StudioKindView.ALLOCATED || !actor.equals(owner)) {
            throw ExceptionCreator.create(PlaybackErrorCode.NOT_ALLOWED);
        }
    }

    private static Optional<PlaybackErrorCode> refusal(
            Action action,
            StudioKindView kind,
            MemberId actor,
            QueueItem item,
            boolean actorInside,
            boolean actorIsAdmin,
            QueuePolicy policy,
            boolean ownerOrRegular) {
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
        if (kind == StudioKindView.ALLOCATED ? policy == QueuePolicy.ANYONE || ownerOrRegular : own) {
            return Optional.empty();
        }
        return Optional.of(PlaybackErrorCode.NOT_ALLOWED);
    }
}
