package com.jeeklee.loft.identity.infrastructure.dao;

import com.jeeklee.loft.identity.application.dao.UserLookupDao;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.identity.infrastructure.entity.QUserJpaEntity;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** Projects only IDs, preserving the onboarding predicates and exact nickname match. */
@Repository
@RequiredArgsConstructor
class UserLookupDaoImpl implements UserLookupDao {
    private final JPAQueryFactory JPAQueryFactory;

    @Override
    public Optional<UserId> onboardedId(UserId id) {
        var u = QUserJpaEntity.userJpaEntity;
        return Optional.ofNullable(JPAQueryFactory.select(u.id)
                        .from(u)
                        .where(u.id.eq(id.value()), u.nicknameName.isNotNull(), u.avatarSkin.isNotNull())
                        .fetchFirst())
                .map(UserId::new);
    }

    @Override
    public Optional<UserId> exactOnboardedId(String name, String tag) {
        var u = QUserJpaEntity.userJpaEntity;
        return Optional.ofNullable(JPAQueryFactory.select(u.id)
                        .from(u)
                        .where(u.nicknameName.eq(name), u.nicknameTag.eq(tag), u.avatarSkin.isNotNull())
                        .fetchFirst())
                .map(UserId::new);
    }
}
