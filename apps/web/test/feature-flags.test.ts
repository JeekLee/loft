import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

const path = (name: string) => fileURLToPath(new URL(`../${name}`, import.meta.url));
const read = (name: string) => (existsSync(path(name)) ? readFileSync(path(name), "utf8") : "");
const repo = (name: string) => read(`../../${name}`);

/** The Dockerfile's build stage, up to the line that runs the web build. */
const buildStageBeforeBuild = () => {
  const dockerfile = read("Dockerfile");
  const stage = dockerfile.slice(0, dockerfile.search(/^FROM nginx/mu));
  return stage.slice(0, stage.indexOf("--filter @loft/web run build"));
};

/**
 * Rule 11 (parallel-rules-m3-m4, ruling R18): unfinished features are on in dev, Vitest and the e2e runs
 * (all `vite` serve = mode development, or mode test). The production image turns a feature on in the Dockerfile's
 * build stage — never in `.env.production`, which `.dockerignore` (`**\/.env.*`) drops from the image build context
 * (M4 final review I2). M4 shipped studios (on); M3 voice stays off until its own last PR.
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

  it("dev and vitest turn playback on (M5, ruling R16)", () => {
    expect(read(".env.development")).toMatch(/^VITE_FEATURE_PLAYBACK=true$/mu);
    expect(read(".env.test")).toMatch(/^VITE_FEATURE_PLAYBACK=true$/mu);
  });

  it("the hermetic and live e2e runs turn playback on", () => {
    expect(read("playwright.config.ts")).toMatch(/VITE_FEATURE_PLAYBACK: "true"/u);
    expect(read("playwright.live.config.ts")).toMatch(/VITE_FEATURE_PLAYBACK: "true"/u);
  });

  it("the production build keeps playback off (M5 turns it on in its last fix PR)", () => {
    expect(read("Dockerfile")).not.toMatch(/VITE_FEATURE_PLAYBACK\s*[:=]/u);
    expect(repo("infra/compose.prod.yml")).not.toMatch(/VITE_FEATURE_PLAYBACK\s*[:=]/u);
  });

  it("perform stays off everywhere through M5 (ruling R12): no env file, e2e config or image build sets it", () => {
    for (const name of [".env.development", ".env.test", "playwright.config.ts", "playwright.live.config.ts", "Dockerfile"]) {
      expect(read(name), name).not.toMatch(/VITE_FEATURE_PERFORM\s*[:=]/u);
    }
    expect(repo("infra/compose.prod.yml")).not.toMatch(/VITE_FEATURE_PERFORM\s*[:=]/u);
  });

  it("the production image build turns studios on in the Dockerfile's build stage, before the web build", () => {
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_STUDIOS=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_STUDIOS=\$\{VITE_FEATURE_STUDIOS\}$/mu);
  });

  it("the production build keeps voice off (M3 turns it on in its own last PR)", () => {
    // Comments may name the flag; neither file may set it (ARG/ENV, build arg or variable).
    expect(read("Dockerfile")).not.toMatch(/VITE_FEATURE_VOICE\s*[:=]/u);
    expect(repo("infra/compose.prod.yml")).not.toMatch(/VITE_FEATURE_VOICE\s*[:=]/u);
  });

  it("no .env file sets a production flag (the image build never sees them)", () => {
    expect(repo(".dockerignore")).toMatch(/^\*\*\/\.env\.\*$/mu);
    for (const name of [".env", ".env.production", ".env.local", ".env.production.local"]) {
      expect(read(name), name).not.toMatch(/VITE_FEATURE_/u);
    }
  });
});
