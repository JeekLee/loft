package com.jeeklee.loft.playback.api.request;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(name = "QueuePolicyRequest")
public record QueuePolicyRequest(
        @Schema(
                allowableValues = {"ANYONE", "OWNER_AND_REGULARS"},
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull
        @JsonDeserialize(using = EnumInputDeserializer.class)
        String policy) {}
