package com.jeeklee.loft.social.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.social.application.port.*;
import com.jeeklee.loft.social.domain.exception.MessageErrorCode;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.*;
import java.util.*;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.context.ApplicationEventPublisher;

/** Wiring for the service tests: fake identity/social/moderation, a movable clock, recorded events and changes. */
final class MessageFixture {
    static final class MovableClock extends Clock {
        Instant now = Instant.parse("2026-11-16T03:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    final MovableClock clock = new MovableClock();
    final InMemoryMessages store = new InMemoryMessages();
    final Map<UserId, MessageMembers.Member> members = new HashMap<>();
    final Set<Set<UserId>> friendships = new HashSet<>();
    final Set<List<UserId>> blocks = new HashSet<>();
    final List<Object> events = new ArrayList<>();
    final MessageChanges changes = mock(MessageChanges.class);
    final ApplicationEventPublisher publisher = events::add;
    final MessageMembers memberPort = new MessageMembers() {
        @Override
        public Optional<Member> find(UserId user) {
            return Optional.ofNullable(members.get(user));
        }

        @Override
        public Optional<UserId> findByHandle(String handle) {
            String[] parts = handle.split("#", -1);
            if (parts.length != 2 || parts[0].isBlank() || !parts[1].matches("\\d{4}"))
                throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(MessageErrorCode.INVALID_REQUEST);
            return members.entrySet().stream()
                    .filter(e -> e.getValue().displayName().equals(parts[0])
                            && e.getValue().tag().equals(parts[1]))
                    .map(Map.Entry::getKey)
                    .findFirst();
        }
    };
    final FriendshipQueries friendPort = new FriendshipQueries(new SocialServiceTest.Memory() {
        @Override
        public boolean areFriends(UserId a, UserId b) {
            return friendships.contains(Set.of(a, b));
        }
    });
    final com.jeeklee.loft.social.application.dao.BlockDao blockPort =
            new com.jeeklee.loft.social.application.support.InMemoryBlocks() {
                @Override
                public boolean exists(UserId blocker, UserId blocked) {
                    return blocks.contains(List.of(blocker, blocked));
                }
            };
    final MessageRateLimits limits = new MessageRateLimits(clock);
    final MessageIds ids = new MessageIds(clock);
    final MessageViews views = new MessageViews(store, memberPort, friendPort, blockPort, clock);
    final MessageService service = new MessageService(store, store, views, changes, limits, ids, publisher, clock);
    final MessageQueries queries = new MessageQueries(store, views, memberPort, limits);
    final MessageSettingsService settings = new MessageSettingsService(store, store, clock);

    private int next = 1000;

    UserId user(String name) {
        UserId id = new UserId(UUID.randomUUID());
        members.put(id, new MessageMembers.Member(name, Integer.toString(next++)));
        return id;
    }

    void befriend(UserId a, UserId b) {
        friendships.add(Set.of(a, b));
    }

    void receive(UserId user, com.jeeklee.loft.social.domain.model.setting.ReceiveSetting setting) {
        store.settings.put(user, setting);
    }

    void block(UserId blocker, UserId blocked) {
        blocks.add(List.of(blocker, blocked));
    }

    MessageService.Sent send(UserId from, UserId to, String body) {
        return service.send(from, to.toString(), body, UUID.randomUUID().toString());
    }

    static void assertCode(ThrowingCallable call, MessageErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
