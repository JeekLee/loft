package com.jeeklee.loft.identity.application.support;

import com.jeeklee.loft.identity.application.port.AvatarCatalog;
import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.AvatarAxis;
import java.util.Map;
import java.util.Set;

/** A small fixed manifest: two options per axis, default = the first of each. */
public final class FakeAvatarCatalog implements AvatarCatalog {

    public static final AvatarAppearance DEFAULT = new AvatarAppearance("tone-1", "bob", "plum", "tee", "none");
    public static final AvatarAppearance OTHER = new AvatarAppearance("tone-2", "buzz", "mint", "hoodie", "cap");

    private static final Map<AvatarAxis, Set<String>> OPTIONS = Map.of(
            AvatarAxis.SKIN, Set.of("tone-1", "tone-2"),
            AvatarAxis.HAIR_STYLE, Set.of("bob", "buzz"),
            AvatarAxis.HAIR_COLOR, Set.of("plum", "mint"),
            AvatarAxis.OUTFIT, Set.of("tee", "hoodie"),
            AvatarAxis.ACCESSORY, Set.of("none", "cap"));

    @Override
    public boolean hasOption(AvatarAxis axis, String id) {
        return OPTIONS.get(axis).contains(id);
    }

    @Override
    public AvatarAppearance defaultAppearance() {
        return DEFAULT;
    }
}
