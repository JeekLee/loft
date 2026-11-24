package com.jeeklee.loft.social.infrastructure.entity;

import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "message_setting")
public class MessageSettingJpaEntity {
    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReceiveSetting receive;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @SuppressWarnings("NullAway.Init")
    protected MessageSettingJpaEntity() {}

    public ReceiveSetting receive() {
        return receive;
    }
}
