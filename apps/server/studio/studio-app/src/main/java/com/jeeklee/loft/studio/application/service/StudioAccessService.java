package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.BadRequestException;
import com.jeeklee.loft.studio.application.port.PasswordHasher;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.Studio;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioPassword;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Checks a guest's password for a locked studio, off the world actor's thread (BCrypt is slow, ADR-0010, ruling
 * R4). After {@link #MAX_FAILURES} wrong passwords within {@link #WINDOW} for one (studio, user) every attempt is
 * {@link PasswordCheck.RateLimited} until the oldest of them is {@link #WINDOW} old; a right password clears the
 * count. The count lives in memory (one server instance, ADR-0002) and resets on restart.
 *
 * <p>An attempt counts as a failure before its hash is compared and is taken back when it matches, so concurrent
 * attempts cannot slip past the limit. The password is never logged, stored or returned.
 */
@Service
public class StudioAccessService {

    public static final int MAX_FAILURES = 5;
    public static final Duration WINDOW = Duration.ofMinutes(10);

    /** Above this many tracked (studio, user) pairs, stale ones are swept on the next attempt. */
    private static final int SWEEP_THRESHOLD = 1024;

    private final StudioRepository studios;
    private final PasswordHasher hasher;
    private final Clock clock;
    private final Map<Attempter, Deque<Instant>> failures = new ConcurrentHashMap<>();

    public StudioAccessService(StudioRepository studios, PasswordHasher hasher, Clock clock) {
        this.studios = studios;
        this.hasher = hasher;
        this.clock = clock;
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
        if (!reserveAttempt(attempter, now)) {
            return new PasswordCheck.RateLimited();
        }
        if (matches(rawPassword, lockHash)) {
            failures.remove(attempter);
            return new PasswordCheck.Ok(studio.lockVersion());
        }
        return new PasswordCheck.Wrong();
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

    /** Records an attempt as a failure unless the limit is reached; false when rate limited. */
    private boolean reserveAttempt(Attempter attempter, Instant now) {
        if (failures.size() > SWEEP_THRESHOLD) {
            sweep(now);
        }
        AtomicBoolean allowed = new AtomicBoolean();
        failures.compute(attempter, (Attempter key, @Nullable Deque<Instant> times) -> {
            Deque<Instant> recent = times == null ? new ArrayDeque<>() : times;
            dropExpired(recent, now);
            if (recent.size() < MAX_FAILURES) {
                recent.addLast(now);
                allowed.set(true);
            }
            return recent;
        });
        return allowed.get();
    }

    private void sweep(Instant now) {
        failures.replaceAll((key, times) -> {
            dropExpired(times, now);
            return times;
        });
        failures.values().removeIf(Deque::isEmpty);
    }

    private static void dropExpired(Deque<Instant> times, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
            times.removeFirst();
        }
    }

    private record Attempter(StudioId studio, MemberId member) {}
}
