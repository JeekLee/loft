package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.BadRequestException;
import com.jeeklee.loft.studio.application.dto.PasswordCheck;
import com.jeeklee.loft.studio.application.port.PasswordHasher;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioPassword;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Checks a guest's password for a locked studio, off the world actor's thread (BCrypt is slow, ADR-0010, ruling
 * R4). After {@link #MAX_FAILURES} wrong passwords within {@link #WINDOW} for one (studio, user) every attempt is
 * {@link PasswordCheck.RateLimited} until the oldest of them is {@link #WINDOW} old; a right password clears the
 * count. The count lives in memory (one server instance, ADR-0002) and resets on restart.
 *
 * <p>An attempt counts as a failure before its hash is compared and is taken back when it matches, so concurrent
 * attempts cannot slip past the limit; a match clears only the failures counted before it. The password is never logged, stored or returned.
 */
@Service
public class StudioAccessService {

    public static final int MAX_FAILURES = 5;
    public static final Duration WINDOW = Duration.ofMinutes(10);

    /** Above this many tracked (studio, user) pairs, expired ones are swept... */
    static final int SWEEP_THRESHOLD = 1024;

    /** ...at most this often, so a sweep is not paid on every attempt. */
    static final Duration SWEEP_INTERVAL = Duration.ofMinutes(1);

    private final StudioRepository studios;
    private final PasswordHasher hasher;
    private final Clock clock;
    private final Map<Attempter, Deque<Reservation>> failures = new ConcurrentHashMap<>();
    /** Epoch millis of the last sweep; 0 = never. */
    private final AtomicLong lastSweepMillis = new AtomicLong();

    public StudioAccessService(StudioRepository studios, PasswordHasher hasher, Clock clock) {
        this.studios = studios;
        this.hasher = hasher;
        this.clock = clock;
    }

    private @Nullable StudioBanService bans;
    private @Nullable StudioRegularsService regulars;
    private com.jeeklee.loft.studio.application.port.@Nullable StudioMembers members;

    @org.springframework.beans.factory.annotation.Autowired
    void admissionServices(
            StudioBanService bans,
            StudioRegularsService regulars,
            com.jeeklee.loft.studio.application.port.StudioMembers members) {
        this.bans = bans;
        this.regulars = regulars;
        this.members = members;
    }

    public PasswordCheck admit(StudioId studioId, MemberId member, String rawPassword) {
        var found = studios.findById(studioId).filter(Studio::active);
        if (found.isEmpty()) return new PasswordCheck.NotFound();
        var admissionBans = java.util.Objects.requireNonNull(bans, "Admission services not initialized");
        var admissionMembers = java.util.Objects.requireNonNull(members, "Admission services not initialized");
        var admissionRegulars = java.util.Objects.requireNonNull(regulars, "Admission services not initialized");
        if (!admissionMembers.isAdmin(member)) {
            var until = admissionBans.activeUntil(studioId, member);
            if (until.isPresent())
                return new PasswordCheck.Banned((int) Math.max(
                        1,
                        (Duration.between(clock.instant(), until.get()).toNanos() + 59_999_999_999L)
                                / 60_000_000_000L));
        }
        if (member.equals(found.get().owner()) || admissionRegulars.isRegular(studioId, member))
            return new PasswordCheck.Privileged();
        if (found.get().lockHash() == null) return new PasswordCheck.NotLocked();
        if (rawPassword.isEmpty()) return new PasswordCheck.Required();
        return checkPassword(studioId, member, rawPassword);
    }

    public PasswordCheck checkPassword(StudioId studioId, MemberId member, String rawPassword) {
        Optional<Studio> found = studios.findById(studioId).filter(Studio::active);
        if (found.isEmpty()) {
            return new PasswordCheck.NotFound();
        }
        Studio studio = found.get();
        String lockHash = studio.lockHash();
        if (lockHash == null) {
            return new PasswordCheck.NotLocked();
        }
        Attempter attempter = new Attempter(studioId, member);
        Instant now = clock.instant();
        Reservation reservation = reserveAttempt(attempter, now);
        if (reservation == null) {
            return new PasswordCheck.RateLimited();
        }
        if (matches(rawPassword, lockHash)) {
            clearUpTo(attempter, reservation);
            return new PasswordCheck.Ok(studio.lockVersion());
        }
        return new PasswordCheck.Wrong();
    }

    /** Number of (studio, user) pairs with a failure still counted; for tests. */
    int trackedPairs() {
        return failures.size();
    }

    private boolean matches(String rawPassword, String lockHash) {
        StudioPassword password;
        try {
            password = StudioPassword.of(rawPassword);
        } catch (BadRequestException e) {
            return false; // outside 4-32 characters: no stored password can match
        }
        return hasher.matches(password, lockHash);
    }

    /** Counts an attempt as a failure unless the limit is reached; null when rate limited. */
    private @Nullable Reservation reserveAttempt(Attempter attempter, Instant now) {
        sweepIfDue(now);
        Reservation reservation = new Reservation(now);
        AtomicBoolean allowed = new AtomicBoolean();
        failures.compute(attempter, (Attempter key, @Nullable Deque<Reservation> times) -> {
            Deque<Reservation> recent = times == null ? new ArrayDeque<>() : times;
            dropExpired(recent, now);
            if (recent.size() < MAX_FAILURES) {
                recent.addLast(reservation);
                allowed.set(true);
            }
            return recent.isEmpty() ? null : recent;
        });
        return allowed.get() ? reservation : null;
    }

    /**
     * A right password clears the failures counted up to and including its own reservation. Attempts reserved
     * after it (still running concurrently) keep their count, so a wrong guess racing a right one is not lost.
     */
    private void clearUpTo(Attempter attempter, Reservation reservation) {
        failures.computeIfPresent(attempter, (Attempter key, Deque<Reservation> times) -> {
            if (times.contains(reservation)) {
                while (times.removeFirst() != reservation) {
                    // drop earlier failures
                }
            }
            return times.isEmpty() ? null : times;
        });
    }

    /**
     * Above {@link #SWEEP_THRESHOLD} tracked pairs, drops expired failures at most once per {@link #SWEEP_INTERVAL}.
     * Each key is handled atomically ({@code computeIfPresent}), so a reservation made meanwhile is never dropped.
     */
    private void sweepIfDue(Instant now) {
        if (failures.size() <= SWEEP_THRESHOLD) {
            return;
        }
        long last = lastSweepMillis.get();
        long nowMillis = now.toEpochMilli();
        if (nowMillis - last < SWEEP_INTERVAL.toMillis() || !lastSweepMillis.compareAndSet(last, nowMillis)) {
            return;
        }
        for (Attempter key : failures.keySet()) {
            failures.computeIfPresent(key, (Attempter k, Deque<Reservation> times) -> {
                dropExpired(times, now);
                return times.isEmpty() ? null : times;
            });
        }
    }

    private static void dropExpired(Deque<Reservation> times, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!times.isEmpty() && !times.peekFirst().at().isAfter(cutoff)) {
            times.removeFirst();
        }
    }

    /** One counted attempt; compared by identity, so two attempts at the same instant stay distinct. */
    @SuppressWarnings("ReferenceEquality")
    private static final class Reservation {
        private final Instant at;

        Reservation(Instant at) {
            this.at = at;
        }

        Instant at() {
            return at;
        }
    }

    private record Attempter(StudioId studio, MemberId member) {}
}
