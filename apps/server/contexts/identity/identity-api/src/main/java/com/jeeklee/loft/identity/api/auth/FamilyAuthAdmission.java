package com.jeeklee.loft.identity.api.auth;

/** Composition contract: called only after identity verifies the refresh bearer. */
@FunctionalInterface
public interface FamilyAuthAdmission {
    void requireFamily(String family);
}
