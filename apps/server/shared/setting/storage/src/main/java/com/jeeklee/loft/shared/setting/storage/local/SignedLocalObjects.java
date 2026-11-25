package com.jeeklee.loft.shared.setting.storage.local;

import com.jeeklee.loft.shared.setting.storage.ObjectStore;
import java.util.Optional;

/**
 * The local object store's read side ({@code loft.storage.kind=local}, development and tests): the signed URLs
 * {@link ObjectStore#readUrl} hands out point at {@code GET /api/storage/local/{key}?exp=&sig=}, which is authorised
 * by the signature alone (an {@code <audio>} element fetches it).
 */
public interface SignedLocalObjects {

    /**
     * The object a signed URL names.
     *
     * @param expires the URL's {@code exp} (Unix seconds)
     * @param signature the URL's {@code sig}
     * @return empty when the signature is right but the object is gone
     * @throws com.jeeklee.loft.shared.exception.ForbiddenException {@code COM-403} a wrong signature, an expired
     *     URL or a key that is not a storage key
     */
    Optional<LocalObject> open(String key, long expires, String signature);
}
