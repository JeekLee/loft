package com.jeeklee.loft.playback.api.request;

import com.jeeklee.loft.playback.domain.model.channel.QueuePolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(name = "QueuePolicyRequest")
public record QueuePolicyRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
        QueuePolicy policy) {}
