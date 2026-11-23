package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.common.MemberId;
import java.util.Optional;

/**
 * Users as playback's callers, read from identity on every request (CONTEXT_MAP {@code playback → identity}, M5 P5):
 * the display name an added item keeps (ruling R17) and the stored role (KI-005: the session's role is a login-time
 * snapshot).
 */
public interface PlaybackMembers {

    /** The member, or empty for an unknown or deleted account or one without a nickname yet. */
    Optional<Member> find(MemberId id);

    /**
     * A member as playback needs them.
     *
     * @param displayName the user's nickname name now, without the {@code #tag} (design spec §7: the full
     *     {@code name#tag} shows only on the home screen, settings and the profile; elsewhere the tag is on hover)
     * @param admin whether the stored account is an admin
     */
    record Member(String displayName, boolean admin) {}
}
