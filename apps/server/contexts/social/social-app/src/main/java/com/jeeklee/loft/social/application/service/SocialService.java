package com.jeeklee.loft.social.application.service;

import static com.jeeklee.loft.social.domain.exception.SocialErrorCode.*;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.lock.AdvisoryLock;
import com.jeeklee.loft.shared.lock.LockNamespace;
import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.dto.SocialView;
import com.jeeklee.loft.social.application.event.*;
import com.jeeklee.loft.social.application.port.*;
import com.jeeklee.loft.social.application.repository.SocialRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;
import com.jeeklee.loft.social.domain.model.request.FriendRules;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.*;

@Service
public class SocialService implements FriendVisits {
    private static final System.Logger LOG = System.getLogger(SocialService.class.getName());
    private final SocialRepository repo;
    private final com.jeeklee.loft.social.application.dao.SocialDao reads;
    private final SocialMembers members;
    private final BlockDao blocks;
    private final FriendStudios studios;
    private final FriendPresence presence;
    private final FriendNotifier notifier;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final Map<UserId, Deque<Instant>> windows = new ConcurrentHashMap<>();
    private final Map<UserId, Cached> locations = new ConcurrentHashMap<>();

    /** Bumped by every perform change; a lookup that overlaps one answers its caller but is not kept. */
    private final AtomicLong presenceChanges = new AtomicLong();

    private record Cached(Instant at, Set<UserId> asked, Map<UserId, FriendPresence.Presence> values) {}

    public SocialService(
            SocialRepository repo,
            com.jeeklee.loft.social.application.dao.SocialDao reads,
            SocialMembers members,
            BlockDao blocks,
            FriendStudios studios,
            FriendPresence presence,
            FriendNotifier notifier,
            Clock clock,
            ApplicationEventPublisher events) {
        this.repo = repo;
        this.reads = reads;
        this.members = members;
        this.blocks = blocks;
        this.studios = studios;
        this.presence = presence;
        this.notifier = notifier;
        this.clock = clock;
        this.events = events;
    }

    public record Sent(FriendRules.Result result, boolean created) {}

    @Transactional
    @AdvisoryLock(namespace = LockNamespace.SOCIAL, key = "'global'")
    public Sent send(UserId me, @Nullable UserId id, @Nullable String handle) {
        if ((id == null) == (handle == null)) throw ExceptionCreator.create(INVALID_HANDLE);
        requireActive(me);
        UserId other = visibleTarget(me, id, handle);
        if (me.equals(other)) throw ExceptionCreator.create(SELF);
        Set<UserId> friends = repo.friends(me);
        if (friends.contains(other)) throw ExceptionCreator.create(ALREADY_FRIENDS);
        List<FriendRequest> requests = repo.requests(me);
        boolean repeated = requests.stream()
                .anyMatch(r -> r.requester().equals(me) && r.addressee().equals(other));
        boolean mutual = requests.stream()
                .anyMatch(r -> r.requester().equals(other) && r.addressee().equals(me));
        var result = FriendRules.request(
                repeated,
                mutual,
                repo.accepts(other),
                friends.size(),
                repo.friends(other).size(),
                (int) requests.stream().filter(r -> r.requester().equals(me)).count());
        if (repeated) return new Sent(result, false);
        if (mutual) {
            friend(me, other);
            return new Sent(result, true);
        }
        Instant now = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        windows.values()
                .forEach(times -> times.removeIf(at -> !at.plusSeconds(3600).isAfter(now)));
        windows.entrySet().removeIf(e -> e.getValue().isEmpty());
        Deque<Instant> times = windows.computeIfAbsent(me, key -> new ArrayDeque<>());
        if (times.size() >= 30) throw ExceptionCreator.create(RATE_LIMIT);
        times.addLast(now);
        repo.request(new FriendRequest(me, other, FriendRequest.Status.PENDING, now));
        events.publishEvent(new FriendRequestSent(me, other, now));
        notifyAfter(Set.of(me, other), FriendNotifier.Kind.REQUESTED);
        return new Sent(result, true);
    }

    private void requireActive(UserId me) {
        if (members.find(me).isEmpty()) throw ExceptionCreator.create(USER_NOT_FOUND);
    }

    // The nil UUID cannot be an account ID (identity uses UUID v7). Unknown targets still take the same block query.
    private static final UserId MISSING_TARGET = new UserId(new UUID(0, 0));

    private UserId visibleTarget(UserId me, @Nullable UserId id, @Nullable String handle) {
        Optional<UserId> resolved;
        try {
            resolved = members.resolve(id, handle);
        } catch (SocialMembers.InvalidHandle e) {
            throw ExceptionCreator.create(INVALID_HANDLE);
        }
        UserId target = resolved.orElse(MISSING_TARGET);
        boolean blocked = blocks.existsEitherWay(me, target);
        if (resolved.isEmpty() || blocked) throw ExceptionCreator.create(USER_NOT_FOUND);
        return target;
    }

    private void requireVisible(UserId me, UserId other) {
        visibleTarget(me, other, null);
    }

    private FriendRequest requestFrom(UserId me, UserId from, boolean received) {
        requireVisible(me, from);
        return repo.requests(me).stream()
                .filter(r -> received
                        ? r.requester().equals(from)
                                && r.addressee().equals(me)
                                && r.status() == FriendRequest.Status.PENDING
                        : r.requester().equals(me) && r.addressee().equals(from))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(RELATION_NOT_FOUND));
    }

    @Transactional
    @AdvisoryLock(namespace = LockNamespace.SOCIAL, key = "'global'")
    public void accept(UserId me, UserId from) {
        requireActive(me);
        requestFrom(me, from, true);
        if (repo.friends(me).size() >= 200 || repo.friends(from).size() >= 200)
            throw ExceptionCreator.create(FRIEND_LIMIT);
        friend(me, from);
    }

    private void friend(UserId a, UserId b) {
        Instant at = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var ending = repo.requests(a).stream()
                .filter(r -> (r.requester().equals(a) && r.addressee().equals(b))
                        || (r.requester().equals(b) && r.addressee().equals(a)))
                .toList();
        repo.befriend(a, b, at);
        ending.forEach(r -> {
            close(r, FriendRequestClosed.Outcome.ACCEPTED);
            events.publishEvent(new FriendRequestAccepted(r.requester(), r.addressee(), at));
        });
        repo.removeRequest(a, b);
        repo.removeRequest(b, a);
        notifyAfter(Set.of(a, b), FriendNotifier.Kind.ACCEPTED);
    }

    @Transactional
    @AdvisoryLock(namespace = LockNamespace.SOCIAL, key = "'global'")
    public void decline(UserId me, UserId from) {
        requireActive(me);
        var request = requestFrom(me, from, true);
        repo.request(request.decline());
        close(request, FriendRequestClosed.Outcome.DECLINED);
        notifyAfter(Set.of(me), FriendNotifier.Kind.DECLINED);
    }

    @Transactional
    @AdvisoryLock(namespace = LockNamespace.SOCIAL, key = "'global'")
    public void cancel(UserId me, UserId to) {
        requireActive(me);
        close(requestFrom(me, to, false), FriendRequestClosed.Outcome.CANCELLED);
        repo.removeRequest(me, to);
        notifyAfter(Set.of(me, to), FriendNotifier.Kind.CANCELLED);
    }

    @Transactional
    @AdvisoryLock(namespace = LockNamespace.SOCIAL, key = "'global'")
    public void unfriend(UserId me, UserId other) {
        requireActive(me);
        requireVisible(me, other);
        if (!repo.unfriend(me, other)) throw ExceptionCreator.create(RELATION_NOT_FOUND);
        events.publishEvent(new FriendshipEnded(me, other));
        notifyAfter(Set.of(me, other), FriendNotifier.Kind.UNFRIENDED);
    }
    /** Joins the block transaction after the block lock: rollback also restores friendships and requests. */
    @Transactional(propagation = Propagation.MANDATORY)
    @AdvisoryLock(namespace = LockNamespace.SOCIAL, key = "'global'")
    public void blocked(UserId a, UserId b) {
        if (repo.unfriend(a, b)) events.publishEvent(new FriendshipEnded(a, b));
        repo.requests(a).stream()
                .filter(r -> r.requester().equals(b) || r.addressee().equals(b))
                .forEach(r -> close(r, FriendRequestClosed.Outcome.CANCELLED));
        repo.removeRequest(a, b);
        repo.removeRequest(b, a);
        notifyAfter(Set.of(a, b), FriendNotifier.Kind.BLOCKED);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @AdvisoryLock(namespace = LockNamespace.SOCIAL, key = "'global'")
    public void forget(UserId me) {
        Set<UserId> affected = new HashSet<>(repo.friends(me));
        repo.requests(me).forEach(r -> affected.add(r.requester().equals(me) ? r.addressee() : r.requester()));
        repo.requests(me).forEach(r -> close(r, FriendRequestClosed.Outcome.CANCELLED));
        repo.forget(me);
        locations.remove(me);
        windows.remove(me);
        if (!affected.isEmpty()) notifyAfter(Set.copyOf(affected), FriendNotifier.Kind.DELETED);
    }

    @Transactional(readOnly = true)
    public boolean settings(UserId me) {
        return reads.accepts(me);
    }

    @Transactional
    @AdvisoryLock(namespace = LockNamespace.SOCIAL, key = "'global'")
    public void settings(UserId me, boolean accepts) {
        requireActive(me);
        repo.settings(me, accepts);
        notifyAfter(Set.of(me), FriendNotifier.Kind.SETTINGS);
    }

    @Transactional(readOnly = true)
    public SocialView list(UserId me) {
        Set<UserId> ids = reads.friends(me);
        // Privacy: even if a legacy row survives, never query presence for a blocked/nonexistent friend.
        Set<UserId> visible = new LinkedHashSet<>();
        ids.forEach(id -> {
            if (members.find(id).isPresent() && !blocks.existsEitherWay(me, id)) visible.add(id);
        });
        Instant now = clock.instant();
        locations.entrySet().removeIf(e -> !e.getValue().at().plusSeconds(5).isAfter(now));
        Cached cached = locations.get(me);
        if (cached == null || !cached.at().plusSeconds(5).isAfter(now)) cached = lookUp(me, visible, now);
        List<SocialView.Friend> friends = new ArrayList<>();
        for (UserId id : visible) {
            var user = members.find(id);
            if (user.isEmpty()) continue;
            var p = cached.values().getOrDefault(id, FriendPresence.Presence.offline());
            SocialView.Room room = null;
            if (p.status() != FriendPresence.Status.OFFLINE && p.roomStudioId() != null)
                room = studios.find(p.roomStudioId())
                        .map(s -> new SocialView.Room(s.id(), s.name(), s.locked()))
                        .orElse(null);
            boolean offline = p.status() == FriendPresence.Status.OFFLINE;
            friends.add(new SocialView.Friend(
                    user.get(),
                    new SocialView.Location(
                            p.status(), offline ? null : p.floor(), room, offline ? null : p.performing()),
                    studios.allocated(id).orElse(null)));
        }
        List<SocialView.Request> received = new ArrayList<>(), sent = new ArrayList<>();
        for (var r : reads.requests(me)) {
            boolean outgoing = r.requester().equals(me);
            UserId other = outgoing ? r.addressee() : r.requester();
            if (blocks.existsEitherWay(me, other)) continue;
            members.find(other).ifPresent(user -> {
                var row = new SocialView.Request(user, r.createdAt());
                if (outgoing) sent.add(row);
                else if (r.status() == FriendRequest.Status.PENDING) received.add(row);
            });
        }
        return new SocialView(List.copyOf(friends), List.copyOf(received), List.copyOf(sent), reads.accepts(me));
    }

    /**
     * Asks the world outside any map lock (final review serverB m2: an eviction never waits on a locate), then keeps
     * the answer only if no perform change overlapped it. A change bumps {@link #presenceChanges} before it evicts, so
     * re-checking after the put covers both orders: a change seen here drops the entry, a later one evicts it.
     */
    private Cached lookUp(UserId me, Set<UserId> visible, Instant now) {
        Set<UserId> asked = Set.copyOf(visible);
        long changes = presenceChanges.get();
        Map<UserId, FriendPresence.Presence> found;
        try {
            found = Map.copyOf(presence.locate(asked));
        } catch (RuntimeException e) {
            found = Map.of();
        }
        Cached fresh = new Cached(now, asked, found);
        // The actor may have answered before a perform change it had not yet applied: use it once, never keep it.
        if (presenceChanges.get() != changes) return fresh;
        locations.put(me, fresh);
        if (presenceChanges.get() != changes) locations.remove(me, fresh);
        return fresh;
    }

    /**
     * M22 R20a (#557): {@code performer} began a perform stage. Every viewer whose cached lookup asked for them looks
     * again on the next list, so the friends row shows "공연 중" on the first refresh after the perform push instead of
     * up to 5 s later. In-memory only; called on the perform-stage-events thread, never under a lock it could wait on.
     */
    public void performStarted(UserId performer) {
        presenceChanges.incrementAndGet();
        locations.entrySet().removeIf(e -> e.getValue().asked().contains(performer));
    }

    /**
     * M22 R20a (#557): the perform stage in studio {@code studioId} ended. A cached performer is always inside the room
     * of the studio whose stage they hold ({@code WorldActor.performing}), so the entries to drop are those with
     * someone performing in that room.
     */
    public void performEnded(String studioId) {
        presenceChanges.incrementAndGet();
        locations
                .entrySet()
                .removeIf(e -> e.getValue().values().values().stream()
                        .anyMatch(p -> p.performing() != null && studioId.equals(p.roomStudioId())));
    }

    @Override
    @Transactional(readOnly = true)
    public FriendVisits.Result studioToVisit(UserId me, UserId friendId) {
        if (!reads.friends(me).contains(friendId)
                || blocks.existsEitherWay(me, friendId)
                || members.find(friendId).isEmpty()) return new FriendVisits.Refused(FriendVisits.Refusal.NOT_FRIEND);
        return studios.allocated(friendId)
                .<FriendVisits.Result>map(s -> new FriendVisits.Studio(s.id()))
                .orElse(new FriendVisits.Refused(FriendVisits.Refusal.NO_STUDIO));
    }

    private void close(FriendRequest request, FriendRequestClosed.Outcome outcome) {
        if (request.status() == FriendRequest.Status.PENDING)
            events.publishEvent(
                    new FriendRequestClosed(request.requester(), request.addressee(), request.createdAt(), outcome));
    }

    private void notifyAfter(Set<UserId> users, FriendNotifier.Kind kind) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    notifier.changed(users, kind);
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.ERROR, "Friend notification failed after commit", e);
                }
            }
        });
    }
}
