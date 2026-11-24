package com.jeeklee.loft.social.infrastructure.repository.jpa;

import com.jeeklee.loft.social.infrastructure.entity.*;
import com.jeeklee.loft.social.infrastructure.repository.jpa.custom.JpaSocialFriendshipRepositoryCustom;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaSocialFriendshipRepository
        extends JpaRepository<SocialFriendshipJpaEntity, SocialFriendshipJpaKey>, JpaSocialFriendshipRepositoryCustom {}
