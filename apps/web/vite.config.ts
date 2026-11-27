import { fileURLToPath, URL } from "node:url";

import { readFileSync } from "node:fs";
import { createRequire } from "node:module";

import react from "@vitejs/plugin-react";
import type { Plugin } from "vite";
import { defineConfig } from "vitest/config";

/**
 * Serves MSW's service worker at /mockServiceWorker.js in the dev server only (`VITE_LOFT_MOCKS=true`,
 * src/app/dev-mocks.ts). Not copied into `public/`, so it never ships in a production build.
 */
function mswDevWorker(): Plugin {
  const require = createRequire(import.meta.url);
  return {
    name: "loft-msw-dev-worker",
    apply: "serve",
    configureServer(server) {
      server.middlewares.use("/mockServiceWorker.js", (_req, res) => {
        res.setHeader("Content-Type", "text/javascript");
        res.end(readFileSync(require.resolve("msw/mockServiceWorker.js")));
      });
    },
  };
}

// The Spring server the dev proxy talks to. Only the live e2e run (playwright.live.config.ts) changes it, so
// it never collides with a `pnpm dev` server on 8080.
const backend = process.env.LOFT_DEV_BACKEND_URL ?? "http://localhost:8080";

// Hermetic e2e only (set by playwright.config.ts's webServer, M21 F05): no file watcher and no HMR client, so an
// edit in the worktree during a run never reloads or remounts a page under test. Every other use keeps HMR.
const frozen = process.env.LOFT_E2E_HERMETIC === "1";

export default defineConfig(({ command }) => ({
  plugins: [react(), mswDevWorker()],
  // `pnpm dev` without the Spring server: VITE_LOFT_MOCKS=true starts the MSW browser mocks (src/app/dev-mocks.ts).
  // A literal `false` in every build, so the mock chunk is dropped from production.
  define: { __LOFT_DEV_MOCKS__: JSON.stringify(command === "serve" && process.env.VITE_LOFT_MOCKS === "true") },
  resolve: {
    alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) },
  },
  server: {
    port: 5173,
    ...(frozen ? { hmr: false, watch: null } : {}),
    // Same routes as nginx (apps/web/nginx.conf). No changeOrigin: the server must see the browser's
    // Host (localhost:5173) so the OAuth redirect_uri, post-login redirects and the session cookie
    // all point at this page, as they point at loft.jeeklee.com in production.
    proxy: {
      "/api/": { target: backend },
      "/oauth2/": { target: backend },
      "/login/oauth2/": { target: backend },
      "/ws": { target: backend, ws: true },
    },
  },
  test: {
    environment: "node",
    // Leave CPU and memory for concurrent builds instead of starting a worker per core.
    maxWorkers: 4,
    // Routed jsdom flows do real rendering and MSW I/O, not a performance assertion.
    testTimeout: 30_000,
    setupFiles: ["./test/setup.ts"],
    include: ["src/**/*.test.{ts,tsx}", "test/**/*.test.{ts,tsx}"],
    restoreMocks: true,
    unstubEnvs: true,
    unstubGlobals: true,
  },
}));
