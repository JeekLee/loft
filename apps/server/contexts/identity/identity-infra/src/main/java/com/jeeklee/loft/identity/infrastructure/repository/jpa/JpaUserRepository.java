package com.jeeklee.loft.identity.infrastructure.repository.jpa;

import com.jeeklee.loft.identity.infrastructure.entity.UserJpaEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaUserRepository extends JpaRepository<UserJpaEntity, String> {
    Optional<UserJpaEntity> findByNicknameNameAndNicknameTag(String name, String tag);

    Optional<UserJpaEntity> findFirstByEmailIgnoreCaseOrderByCreatedAtAsc(String email);

    Optional<UserJpaEntity> findByGoogleSubject(String googleSubject);

    @Query("select u.nicknameTag from UserJpaEntity u where u.nicknameKey = :nameKey")
    List<String> findNicknameTagsByNicknameKey(@Param("nameKey") String nameKey);
}
