package com.jeeklee.loft.identity.api.support;

import com.jeeklee.loft.identity.application.port.AvatarCatalog;
import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.AvatarAxis;
import java.util.Map;
import java.util.Set;

/** A small fixed avatar manifest for tests without the real one: two options per axis. */
public final class FixedAvatarCatalog implements AvatarCatalog {

    static final AvatarAppearance DEFAULT = new AvatarAppearance("tone-2", "short", "brown", "tee", "none");
    static final AvatarAppearance OTHER = new AvatarAppearance("tone-4", "ponytail", "mint", "hoodie", "cap");

    private static final Map<AvatarAxis, Set<String>> OPTIONS = Map.of(
            AvatarAxis.SKIN, Set.of(DEFAULT.skin(), OTHER.skin()),
            AvatarAxis.HAIR_STYLE, Set.of(DEFAULT.hairStyle(), OTHER.hairStyle()),
            AvatarAxis.HAIR_COLOR, Set.of(DEFAULT.hairColor(), OTHER.hairColor()),
            AvatarAxis.OUTFIT, Set.of(DEFAULT.outfit(), OTHER.outfit()),
            AvatarAxis.ACCESSORY, Set.of(DEFAULT.accessory(), OTHER.accessory()));

    @Override
    public boolean hasOption(AvatarAxis axis, String id) {
        return OPTIONS.get(axis).contains(id);
    }

    @Override
    public AvatarAppearance defaultAppearance() {
        return DEFAULT;
    }
}
