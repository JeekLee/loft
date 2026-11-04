package com.jeeklee.loft.upload.api;

/**
 * The M5 feature flag (parallel rule 11, ruling R16). While {@value #PROPERTY} is not {@code true} (the production
 * default) the upload controllers are not created, so {@code /api/uploads/**}, {@code /api/me/uploads} and {@code
 * /api/storage/local/**} answer like any unknown path (404 once logged in; the storage path answers 404 to anyone).
 * The dev and e2e profiles and the integration tests turn it on. The rest of the BC (tables, the account-deletion
 * cleanup, the removal sweep) runs either way: without the endpoints nothing can create an upload.
 */
public final class UploadFeature {

    public static final String PROPERTY = "loft.features.playback";

    private UploadFeature() {}
}
