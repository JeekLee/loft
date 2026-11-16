package com.jeeklee.loft.studio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.domain.model.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.User;
import com.jeeklee.loft.identity.domain.model.UserId;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.support.IntegrationTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * TD-015 / KI-029 (#538): deleting an account deletes that user's pending studio application (ruling R1; decided
 * rows stay), and approving the application of an account that no longer exists is refused with {@code STU-040}
 * without allocating anything.
 */
@IntegrationTest
class StudioApplicationDeletionIT {

    private static final MemberId ADMIN = new MemberId(UUID.randomUUID().toString());

    @Autowired
    UserRepository users;

    @Autowired
    AccountService accounts;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    StudioQueries queries;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void deletingAnAccountDeletesOnlyItsPendingApplication() {
        MemberId leaving = register("leaving");
        MemberId staying = register("staying");
        MemberId rejected = register("rejected");
        MemberId approved = register("approved");

        ApplicationId leavingPending = applications.submit(leaving, "떠나는방", "소개");
        ApplicationId stayingPending = applications.submit(staying, "남는방", "");
        ApplicationId rejectedId = applications.submit(rejected, "거절방", "");
        allocation.reject(rejectedId, ADMIN, "사유");
        ApplicationId approvedId = applications.submit(approved, "승인방", "");
        allocation.approve(approvedId, ADMIN);

        accounts.delete(new UserId(rejected.value()));
        accounts.delete(new UserId(approved.value()));
        accounts.delete(new UserId(leaving.value())); // AFTER_COMMIT cleanup has committed when this returns.

        assertThat(status(leavingPending)).isNull();
        assertThat(status(stayingPending)).isEqualTo("PENDING");
        assertThat(status(rejectedId)).isEqualTo("REJECTED");
        assertThat(status(approvedId)).isEqualTo("APPROVED");
    }

    @Test
    void approvingTheApplicationOfADeletedAccountIsRefusedAndAllocatesNothing() {
        MemberId gone = register("gone");
        accounts.delete(new UserId(gone.value()));
        // A missed or late cleanup: the pending row exists although the account does not.
        ApplicationId pending = applications.submit(gone, "유령방", "");
        int studiosBefore = count("select count(*) from loft.studio");
        int floorsBefore = count("select count(*) from loft.studio_floor");

        assertThatThrownBy(() -> allocation.approve(pending, ADMIN))
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(StudioErrorCode.APPLICANT_DELETED);

        assertThat(status(pending)).isEqualTo("PENDING");
        assertThat(queries.ownedActive(gone)).isEmpty();
        assertThat(count("select count(*) from loft.studio")).isEqualTo(studiosBefore);
        assertThat(count("select count(*) from loft.studio_floor")).isEqualTo(floorsBefore);
    }

    private MemberId register(String subject) {
        String unique = subject + "-" + UUID.randomUUID();
        User user = users.save(User.register(
                new UserId(UUID.randomUUID().toString()),
                new GoogleAccount(unique, unique + "@example.com", true),
                Instant.parse("2026-11-16T00:00:00Z")));
        return new MemberId(user.id().value());
    }

    private String status(ApplicationId id) {
        return jdbc
                .query(
                        "select status from loft.studio_application where id = ?",
                        (rs, n) -> rs.getString(1),
                        id.value())
                .stream()
                .findFirst()
                .orElse(null);
    }

    private int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class);
        return n == null ? 0 : n;
    }
}
