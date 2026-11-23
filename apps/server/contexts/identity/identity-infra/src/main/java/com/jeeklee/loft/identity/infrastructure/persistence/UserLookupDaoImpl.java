package com.jeeklee.loft.identity.infrastructure.persistence;

import com.jeeklee.loft.identity.application.dao.UserLookupDao;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Selects only an ID; all-or-none nickname/avatar constraints make these onboarding predicates sufficient. */
@Repository
class UserLookupDaoImpl implements UserLookupDao {
    private final JdbcTemplate jdbc;

    UserLookupDaoImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<UserId> onboardedId(UserId id) {
        return jdbc
                .query(
                        "SELECT id FROM loft.users WHERE id=? AND nickname_name IS NOT NULL AND avatar_skin IS NOT NULL",
                        (r, n) -> new UserId(r.getString(1)),
                        id.value())
                .stream()
                .findFirst();
    }

    @Override
    public Optional<UserId> exactOnboardedId(String name, String tag) {
        return jdbc
                .query(
                        "SELECT id FROM loft.users WHERE nickname_name=? AND nickname_tag=? AND avatar_skin IS NOT NULL",
                        (r, n) -> new UserId(r.getString(1)),
                        name,
                        tag)
                .stream()
                .findFirst();
    }
}
