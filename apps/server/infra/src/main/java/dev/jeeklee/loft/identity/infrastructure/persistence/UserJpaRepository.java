package dev.jeeklee.loft.identity.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserJpaRepository extends JpaRepository<UserJpaEntity, String> {

    Optional<UserJpaEntity> findByGoogleSubject(String googleSubject);

    @Query("select u.nicknameTag from UserJpaEntity u where u.nicknameKey = :nameKey")
    List<String> findNicknameTagsByNicknameKey(@Param("nameKey") String nameKey);
}
