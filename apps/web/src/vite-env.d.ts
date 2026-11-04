interface ImportMetaEnv {
  readonly VITE_WS_URL?: string;
}

/** True only in `pnpm dev` with VITE_LOFT_MOCKS=true (vite.config.ts `define`): run against the MSW mocks. */
declare const __LOFT_DEV_MOCKS__: boolean;
