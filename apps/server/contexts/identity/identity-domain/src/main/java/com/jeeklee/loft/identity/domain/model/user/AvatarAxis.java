package com.jeeklee.loft.identity.domain.model.user;

/**
 * One customizable axis of the layered avatar. {@link #id()} is the axis id in M2a's {@code avatar-manifest.json}
 * ({@code axes[].id}), the only source of the option ids per axis.
 */
public enum AvatarAxis {
    SKIN("skin"),
    HAIR_STYLE("hairStyle"),
    HAIR_COLOR("hairColor"),
    OUTFIT("outfit"),
    ACCESSORY("accessory");

    private final String id;

    AvatarAxis(String id) {
        this.id = id;
    }

    /** The manifest's axis id. */
    public String id() {
        return id;
    }
}
