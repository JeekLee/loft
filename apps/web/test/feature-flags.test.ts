import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

const path = (name: string) => fileURLToPath(new URL(`../${name}`, import.meta.url));
const read = (name: string) => (existsSync(path(name)) ? readFileSync(path(name), "utf8") : "");

/**
 * Rule 11 (parallel-rules-m3-m4, ruling R18): unfinished features are on in dev, Vitest and the e2e runs
 * (all `vite` serve = mode development, or mode test) and off in the production build (mode production).
 */
describe("feature flags per mode", () => {
  it("dev (pnpm dev, hermetic e2e, e2e:live) and vitest turn studios on", () => {
    expect(read(".env.development")).toMatch(/^VITE_FEATURE_STUDIOS=true$/mu);
    expect(read(".env.test")).toMatch(/^VITE_FEATURE_STUDIOS=true$/mu);
  });

  it("dev and vitest turn voice on (M3, ruling R17)", () => {
    expect(read(".env.development")).toMatch(/^VITE_FEATURE_VOICE=true$/mu);
    expect(read(".env.test")).toMatch(/^VITE_FEATURE_VOICE=true$/mu);
  });

  it("the production build never sets a feature flag", () => {
    for (const name of [".env", ".env.production", ".env.local", ".env.production.local", "Dockerfile"]) {
      expect(read(name), name).not.toMatch(/VITE_FEATURE_/u);
    }
  });
});
