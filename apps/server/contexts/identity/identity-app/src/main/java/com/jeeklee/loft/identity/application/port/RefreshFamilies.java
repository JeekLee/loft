package com.jeeklee.loft.identity.application.port;

import com.jeeklee.loft.identity.application.dto.RefreshFamily;
import java.util.Optional;

public interface RefreshFamilies {
    void create(RefreshFamily family);

    Optional<RefreshFamily> find(String familyId);

    /** Current or immediately previous digest; this check alone grants no rotation or revocation. */
    boolean verifies(String familyId, long generation, String digest);
    /** Atomically checks generation/digest and replaces the current digest, preserving absolute expiry. */
    void rotate(String familyId, long generation, String digest, String successorDigest);

    /** Atomic digest-verified family deletion; absence is success, dependency failure is not. */
    void revokeBearer(String familyId, long generation, String digest);

    void revoke(String familyId);
}
