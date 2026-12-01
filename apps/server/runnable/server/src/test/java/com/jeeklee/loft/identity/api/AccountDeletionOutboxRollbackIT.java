package com.jeeklee.loft.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.jeeklee.loft.identity.application.port.IntegrationEvents;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Compiled by build; execution requires the separately opted-in integrationTest task. */
@IntegrationTest
@ActiveProfiles("e2e")
class AccountDeletionOutboxRollbackIT {
    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @MockitoBean
    IntegrationEvents events;

    @Test
    void outboxFailureRollsBackTheActualAccountDeletion() {
        var http = new LoftHttp(port);
        var cookie = http.devLogin("outbox-rollback@example.com", "탈퇴검증");
        var user = users.findByGoogleSubject("dev:outbox-rollback@example.com").orElseThrow();
        doThrow(new IllegalStateException("outbox unavailable")).when(events).publish(any());

        assertThat(http.send("DELETE", "/api/me", cookie, null, true).statusCode())
                .isEqualTo(500);
        assertThat(users.findById(user.id())).isPresent();
    }
}
