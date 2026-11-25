package com.jeeklee.loft.identity;

import static com.jeeklee.loft.identity.StoredUserFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.NicknameService;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Review Focus 3: the same name set by many users at once never yields a duplicate (name key, tag). */
@IntegrationTest
class NicknameConcurrencyIT {

    private static final int USERS = 20;

    @Autowired
    UserRepository users;

    @Autowired
    NicknameService nicknames;

    @Test
    void twentyUsersSettingTheSameNameAtOnceGetDistinctTags() throws Exception {
        List<UserId> ids = new ArrayList<>();
        for (int i = 0; i < USERS; i++) {
            ids.add(users.save(user("concurrent-" + i)).id());
        }
        CountDownLatch start = new CountDownLatch(1);
        List<Future<User>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(USERS)) {
            for (UserId id : ids) {
                results.add(pool.submit(() -> {
                    start.await();
                    return nicknames.set(id, "루나");
                }));
            }
            start.countDown();
            for (Future<User> result : results) {
                // get() rethrows any exception from set(): none is expected.
                result.get(60, TimeUnit.SECONDS);
            }
        }

        Set<NicknameTag> stored = ids.stream()
                .map(id -> users.findById(id)
                        .orElseThrow()
                        .nicknameIfSet()
                        .orElseThrow()
                        .tag())
                .collect(Collectors.toSet());
        assertThat(stored).hasSize(USERS);
        assertThat(users.findTakenTags("루나")).isEqualTo(stored);
    }
}
