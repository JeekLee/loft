package com.jeeklee.loft.identity.domain.model.user;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.util.Objects;

/**
 * A chosen avatar look: one option id per {@link AvatarAxis}. Which ids exist is decided by the avatar manifest
 * (application port {@code AvatarCatalog}), not here: a stored appearance may hold an id a later manifest dropped,
 * and readers replace such ids with the manifest default (ruling R11).
 */
@CheckReturnValue
public record AvatarAppearance(String skin, String hairStyle, String hairColor, String outfit, String accessory) {

    public AvatarAppearance {
        Objects.requireNonNull(skin, "skin");
        Objects.requireNonNull(hairStyle, "hairStyle");
        Objects.requireNonNull(hairColor, "hairColor");
        Objects.requireNonNull(outfit, "outfit");
        Objects.requireNonNull(accessory, "accessory");
    }

    /** The option id chosen on {@code axis}. */
    public String option(AvatarAxis axis) {
        return switch (axis) {
            case SKIN -> skin;
            case HAIR_STYLE -> hairStyle;
            case HAIR_COLOR -> hairColor;
            case OUTFIT -> outfit;
            case ACCESSORY -> accessory;
        };
    }

    /** A copy with option {@code id} on {@code axis}. */
    public AvatarAppearance withOption(AvatarAxis axis, String id) {
        return switch (axis) {
            case SKIN -> new AvatarAppearance(id, hairStyle, hairColor, outfit, accessory);
            case HAIR_STYLE -> new AvatarAppearance(skin, id, hairColor, outfit, accessory);
            case HAIR_COLOR -> new AvatarAppearance(skin, hairStyle, id, outfit, accessory);
            case OUTFIT -> new AvatarAppearance(skin, hairStyle, hairColor, id, accessory);
            case ACCESSORY -> new AvatarAppearance(skin, hairStyle, hairColor, outfit, id);
        };
    }
}
