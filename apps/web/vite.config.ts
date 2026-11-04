import { fileURLToPath, URL } from "node:url";

import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

// The Spring server the dev proxy talks to. Only the live e2e run (playwright.live.config.ts) changes it, so
// it never collides with a `pnpm dev` server on 8080.
const backend = process.env.LOFT_DEV_BACKEND_URL ?? "http://localhost:8080";

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) },
  },
  server: {
    port: 5173,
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
    include: ["src/**/*.test.{ts,tsx}", "test/**/*.test.{ts,tsx}"],
    restoreMocks: true,
    unstubEnvs: true,
    unstubGlobals: true,
  },
});
