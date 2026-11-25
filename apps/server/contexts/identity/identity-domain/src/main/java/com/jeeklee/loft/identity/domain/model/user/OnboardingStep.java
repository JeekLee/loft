package com.jeeklee.loft.identity.domain.model.user;

/** Where a user is in onboarding: the next missing step, or {@link #COMPLETE}. */
public enum OnboardingStep {
    /** No nickname yet (first step). */
    NICKNAME,
    /** Nickname set, no avatar yet (second step). */
    AVATAR,
    /** Nickname and avatar set: the user may enter the building ({@code /ws}) and use the whole API. */
    COMPLETE;

    public static OnboardingStep of(String value) {
        return com.jeeklee.loft.shared.enums.EnumValues.of(OnboardingStep.class, value);
    }
}
