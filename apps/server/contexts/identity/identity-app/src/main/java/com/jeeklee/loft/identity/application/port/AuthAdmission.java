package com.jeeklee.loft.identity.application.port;

/** Called only for a storage-verified opaque bearer, never a family ID parsed from untrusted input. */
@FunctionalInterface
public interface AuthAdmission {
    void requireFamily(String familyId);
}
