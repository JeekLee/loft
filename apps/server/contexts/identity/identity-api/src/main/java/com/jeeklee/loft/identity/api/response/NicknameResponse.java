package com.jeeklee.loft.identity.api.response;

import com.jeeklee.loft.identity.domain.model.user.Nickname;
import io.swagger.v3.oas.annotations.media.Schema;

/** A nickname as the web shows it ({@code Viewer.nickname}). */
@Schema(name = "ViewerNickname")
public record NicknameResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Normalized name", example = "루나")
        String name,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "4 digits, 0000-9999",
                pattern = "^[0-9]{4}$",
                example = "0427")
        String tag,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "name#tag", example = "루나#0427")
        String display) {

    public static NicknameResponse of(Nickname nickname) {
        return new NicknameResponse(nickname.name().value(), nickname.tag().value(), nickname.display());
    }
}
