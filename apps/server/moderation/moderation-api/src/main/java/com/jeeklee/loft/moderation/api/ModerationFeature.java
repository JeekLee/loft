package com.jeeklee.loft.moderation.api;

/**
 * The M3 feature flag (ruling R17). While {@value #PROPERTY} is not {@code true} ({@code application.yml}'s default;
 * production turns it on through {@code compose.prod.yml}, ruling R24) the
 * moderation controllers are not created, so {@code /api/me/blocks/**}, {@code /api/reports} and {@code
 * /api/admin/reports} answer like any unknown path (404 once logged in). The {@code dev} and {@code e2e} profiles turn
 * it on. The rest of the BC (tables, the account-deletion cleanup) runs either way: without the endpoints nothing can
 * create a block or a report.
 */
public final class ModerationFeature {

    public static final String PROPERTY = "loft.features.voice";

    private ModerationFeature() {}
}
