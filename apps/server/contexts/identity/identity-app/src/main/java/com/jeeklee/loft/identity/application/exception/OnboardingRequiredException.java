package com.jeeklee.loft.identity.application.exception;

import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.shared.exception.ForbiddenException;

/** Identity's incomplete-onboarding response, available to its API without exporting the domain. */
public class OnboardingRequiredException extends ForbiddenException {
    public OnboardingRequiredException() {
        super(IdentityErrorCode.ONBOARDING_REQUIRED);
    }
}
