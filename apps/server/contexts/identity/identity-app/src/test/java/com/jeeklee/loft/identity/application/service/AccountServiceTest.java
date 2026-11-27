package com.jeeklee.loft.identity.application.service;

import static com.jeeklee.loft.identity.application.support.IdentityTestUsers.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.application.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AccountServiceTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final List<Object> published = new ArrayList<>();
    private final AccountService service = new AccountService(
            users,
            event -> {
                // Deleted before the event goes out, so listeners never see the user.
                if (event instanceof UserDeletedEvent deleted) {
                    assertThat(users.findById(deleted.userId())).isEmpty();
                }
                published.add(event);
            },
            fact -> {},
            java.time.Clock.systemUTC());

    @Test
    void deletesThenPublishesUserDeletedEvent() {
        User me = user("me");
        User other = user("other");
        users.put(me);
        users.put(other);

        service.delete(me.id());

        assertThat(users.findById(me.id())).isEmpty();
        assertThat(users.findById(other.id())).isPresent();
        assertThat(published).containsExactly(new UserDeletedEvent(me.id()));
    }

    @Test
    void unknownUserIsNotFoundAndPublishesNothing() {
        assertThatThrownBy(() -> service.delete(new UserId("01890a5d-ac96-774b-bcce-b302099a8057")))
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(IdentityErrorCode.USER_NOT_FOUND);
        assertThat(published).isEmpty();
    }

    @Test
    void getReturnsTheStoredUser() {
        User me = user("me");
        users.put(me);

        assertThat(service.get(me.id()).id()).isEqualTo(me.id());
    }

    @Test
    void getOfAnUnknownUserIsNotFound() {
        assertThatThrownBy(() -> service.get(new UserId("01890a5d-ac96-774b-bcce-b302099a8057")))
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(IdentityErrorCode.USER_NOT_FOUND);
    }
}
