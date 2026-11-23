package com.jeeklee.loft.identity.domain.service;

import static com.jeeklee.loft.identity.domain.IdentityAssertions.assertFailsWith;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class NicknameTagAllocatorTest {

    private final NicknameTagAllocator allocator = new NicknameTagAllocator();

    @Test
    void returnsTheRandomTagWhenFree() {
        assertThat(allocator.allocate(Set.of(), bound -> 4242)).isEqualTo(NicknameTag.of(4242));
    }

    @Test
    void asksForTagsBelowTenThousand() {
        AtomicInteger seenBound = new AtomicInteger();
        allocator.allocate(Set.of(), bound -> {
            seenBound.set(bound);
            return 1;
        });
        assertThat(seenBound).hasValue(NicknameTag.COUNT);
    }

    @Test
    void retriesRandomlyBeforeScanning() {
        AtomicInteger calls = new AtomicInteger();
        IntUnaryOperator random = bound -> calls.getAndIncrement() < 5 ? 10 : 20;

        assertThat(allocator.allocate(Set.of(NicknameTag.of(10)), random)).isEqualTo(NicknameTag.of(20));
    }

    @Test
    void scansForTheSmallestFreeTagAfterTwentyRandomMisses() {
        Set<NicknameTag> taken = new HashSet<>(Set.of(NicknameTag.of(0), NicknameTag.of(1), NicknameTag.of(5)));
        AtomicInteger calls = new AtomicInteger();

        NicknameTag tag = allocator.allocate(taken, bound -> {
            calls.incrementAndGet();
            return 5;
        });

        assertThat(tag).isEqualTo(NicknameTag.of(2));
        assertThat(calls).hasValue(NicknameTagAllocator.RANDOM_ATTEMPTS);
    }

    @Test
    void failsWhenAllTenThousandTagsAreTaken() {
        Set<NicknameTag> all =
                IntStream.range(0, NicknameTag.COUNT).mapToObj(NicknameTag::of).collect(Collectors.toSet());

        assertFailsWith(IdentityErrorCode.NICKNAME_TAGS_EXHAUSTED, () -> allocator.allocate(all, bound -> 0));
    }
}
