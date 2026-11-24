package com.jeeklee.loft.social.infrastructure.repository.jpa;

import com.jeeklee.loft.social.infrastructure.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaSocialFriendRequestRepository
        extends JpaRepository<SocialFriendRequestJpaEntity, SocialFriendRequestJpaKey> {}
