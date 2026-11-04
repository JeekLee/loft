import { clientEnv } from "./client-env";

/**
 * Feature flags for gating UI (`clientEnv.features`, read once at load: they are build-time values).
 * Tests that need a flag off mock this module.
 */
export const features = clientEnv.features;
