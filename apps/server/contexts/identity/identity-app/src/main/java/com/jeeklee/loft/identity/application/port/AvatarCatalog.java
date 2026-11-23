package com.jeeklee.loft.identity.application.port;

import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.AvatarAxis;

/**
 * The avatar options that exist now: M2a's {@code avatar-manifest.json}, the only source of option ids (copied onto
 * the server's classpath at build time, never listed by hand).
 */
public interface AvatarCatalog {

    /** True if {@code id} is an option of {@code axis} in the current manifest. */
    boolean hasOption(AvatarAxis axis, String id);

    /** The manifest's default look; every id in it is an option of its axis. */
    AvatarAppearance defaultAppearance();
}
