package com.jeeklee.loft.studio.application.port;

import com.jeeklee.loft.studio.application.dto.MemberName;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import java.util.Collection;
import java.util.Map;

/**
 * Names of members for the admin screens (CONTEXT_MAP {@code studio → identity}; implemented in {@code studio-infra}
 * over identity's application layer). The studio stores members as ids only and never their names.
 */
public interface StudioMembers {
    default java.util.Optional<MemberId> findExactNickname(String name, String tag) {
        return java.util.Optional.empty();
    }

    /** Whether the account exists and has completed onboarding (event ownership authorization). */
    default boolean onboarded(MemberId member) {
        return exists(member);
    }

    default boolean isAdmin(MemberId member) {
        return false;
    }

    /**
     * Whether {@code member}'s account still exists. The default asks {@link #namesOf}, whose result leaves deleted
     * accounts out.
     */
    default boolean exists(MemberId member) {
        return namesOf(java.util.List.of(member)).containsKey(member);
    }

    /**
     * The current name and tag of each of {@code members} whose account still exists, keyed by member. A deleted
     * account is missing from the result (the admin screens then show it as deleted, ruling R23). An account
     * without a nickname would be missing too, but cannot be a member here: the onboarding guard refuses every
     * studio call before the nickname step ({@code OnboardingGuardFilter}).
     */
    Map<MemberId, MemberName> namesOf(Collection<MemberId> members);
}
