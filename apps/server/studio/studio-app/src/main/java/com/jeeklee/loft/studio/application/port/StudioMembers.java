package com.jeeklee.loft.studio.application.port;

import com.jeeklee.loft.studio.domain.model.MemberId;
import java.util.Collection;
import java.util.Map;

/**
 * Names of members for the admin screens (CONTEXT_MAP {@code studio → identity}; implemented in {@code studio-infra}
 * over identity's application layer). The studio stores members as ids only and never their names.
 */
public interface StudioMembers {

    /**
     * The current name and tag of each of {@code members} that still has one. A deleted account, or one without a
     * nickname yet, is missing from the result.
     */
    Map<MemberId, MemberName> namesOf(Collection<MemberId> members);
}
