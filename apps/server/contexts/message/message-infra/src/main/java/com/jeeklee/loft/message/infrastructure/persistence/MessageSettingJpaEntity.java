package com.jeeklee.loft.message.infrastructure.persistence;

import com.jeeklee.loft.message.domain.model.setting.ReceiveSetting;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "message_setting")
class MessageSettingJpaEntity {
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

    ReceiveSetting receive() {
        return receive;
    }
}
