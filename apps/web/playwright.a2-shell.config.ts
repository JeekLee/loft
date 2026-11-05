import { defineConfig } from "@playwright/test";
import base from "./playwright.config";
// Opt-in visual matrix; keep it outside the normal hermetic suite.
export default defineConfig(base, { testIgnore: ["live/**", "load/**"], testMatch: /a2-shell\.spec\.ts$/ });
