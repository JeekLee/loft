package com.jeeklee.loft.social.infrastructure.repository.jpa;

import com.jeeklee.loft.social.infrastructure.entity.*;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaSocialSettingsRepository extends JpaRepository<SocialSettingsJpaEntity, UUID> {}
