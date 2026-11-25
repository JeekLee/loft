package com.jeeklee.loft.identity;

import static com.jeeklee.loft.identity.StoredUserFixtures.user;
import static com.jeeklee.loft.identity.StoredUserFixtures.userWithNickname;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.identity.application.port.RandomPort;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.NicknameService;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.support.IntegrationTest;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Forces the race behind Review Focus 3 deterministically on PostgreSQL: a rival commits {@code Luna#0007} after
 * the user's taken-tag read but before the save. The save must hit {@code users_nickname_uk}, the failed
 * transaction must leave nothing behind, and the retry (fresh transaction, fresh taken tags) must pick another tag.
 */
@IntegrationTest
class NicknameRetryIT {

    private static final int CLASHING_TAG = 7;
    private static final int RETRY_TAG = 8;

    @MockitoBean
    RandomPort random;

    @Autowired
    NicknameService nicknames;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void aClashAtSaveIsRetriedInAFreshTransactionWithAnotherTag() {
        User me = users.save(user("me"));
        long versionBefore = versionOf(me);
        AtomicReference<User> rival = new AtomicReference<>();
        // 1st draw: the rival takes Luna#0007 (committed in its own transaction) and we draw 7 as well.
        // 2nd draw (retry): 7 is now visibly taken, so the allocator draws again and gets 8.
        when(random.nextInt(anyInt()))
                .thenAnswer(call -> {
                    rival.set(users.save(userWithNickname("rival", "Luna", CLASHING_TAG)));
                    return CLASHING_TAG;
                })
                .thenReturn(CLASHING_TAG, RETRY_TAG);

        User named = nicknames.set(me.id(), "luna");

        assertThat(rival.get()).as("rival committed before our first save").isNotNull();
        verify(random, times(3)).nextInt(NicknameTag.COUNT);
        assertThat(named.nicknameIfSet().orElseThrow().tag()).isEqualTo(NicknameTag.of(RETRY_TAG));
        assertThat(users.findTakenTags("luna"))
                .containsExactlyInAnyOrder(NicknameTag.of(CLASHING_TAG), NicknameTag.of(RETRY_TAG));
        // The rival is untouched and the failed attempt left no partial state: exactly one update of my row.
        User storedRival = users.findById(rival.get().id()).orElseThrow();
        assertThat(storedRival.nicknameIfSet().orElseThrow().display()).isEqualTo("Luna#0007");
        assertThat(versionOf(users.findById(me.id()).orElseThrow())).isEqualTo(versionBefore + 1);
        assertThat(jdbc.queryForObject("select count(*) from loft.users", Integer.class))
                .isEqualTo(2);
    }

    private static long versionOf(User user) {
        Long version = user.version();
        assertThat(version).isNotNull();
        return version;
    }
}
