interface ImportMetaEnv {
  readonly VITE_FEATURE_STUDIO_EVENTS?: string;
  readonly VITE_FEATURE_STUDIO_NEON?: string;
  readonly VITE_WS_URL?: string;
  /** "true" turns the M4 studio screens on (src/shared/config/client-env.ts `ClientFeatures`). */
  /** "true" turns M3 voice on: LiveKit connection, mic, speaking state (src/shared/config/client-env.ts `ClientFeatures`). */
  readonly VITE_FEATURE_VOICE?: string;
  /** "true" turns M5 playback on: the synced player, hall music, playback screens (src/shared/config/client-env.ts `ClientFeatures`). */
  readonly VITE_FEATURE_PERFORM?: string;
  /** "true" turns M22 messages (쪽지) on: ✉ HUD button, 쪽지함, popover item (src/shared/config/client-env.ts `ClientFeatures`). */
  readonly VITE_FEATURE_MESSAGES?: string;
}

/** True only in `pnpm dev` with VITE_LOFT_MOCKS=true (vite.config.ts `define`): run against the MSW mocks. */
declare const __LOFT_DEV_MOCKS__: boolean;
