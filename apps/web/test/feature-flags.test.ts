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

/** Voice/perform/messages remain LiveKit and capability gates, with shipped production defaults. */
describe("feature flags per mode", () => {

  it("dev and vitest turn voice on (M3, ruling R17)", () => {
    expect(read(".env.development")).toMatch(/^VITE_FEATURE_VOICE=true$/mu);
    expect(read(".env.test")).toMatch(/^VITE_FEATURE_VOICE=true$/mu);
  });

  it("studio events is on in dev/vitest and on in the production image (M23 LAUNCH)", () => {
    expect(read(".env.development")).toMatch(/^VITE_FEATURE_STUDIO_EVENTS=true$/mu);
    expect(read(".env.test")).toMatch(/^VITE_FEATURE_STUDIO_EVENTS=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_STUDIO_EVENTS=true$/mu);
    expect(repo("infra/compose.prod.yml")).toMatch(/^\s+LOFT_FEATURES_STUDIO_EVENTS: \$\{LOFT_FEATURES_STUDIO_EVENTS:-true\}$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_STUDIO_EVENTS=\$\{VITE_FEATURE_STUDIO_EVENTS\}$/mu);
  });

  it("studio neon is on in dev/vitest and on in the production image (M23 LAUNCH)", () => {
    expect(read(".env.development")).toMatch(/^VITE_FEATURE_STUDIO_NEON=true$/mu);
    expect(read(".env.test")).toMatch(/^VITE_FEATURE_STUDIO_NEON=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_STUDIO_NEON=true$/mu);
    expect(repo("infra/compose.prod.yml")).toMatch(/^\s+LOFT_FEATURES_STUDIO_NEON: \$\{LOFT_FEATURES_STUDIO_NEON:-true\}$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_STUDIO_NEON=\$\{VITE_FEATURE_STUDIO_NEON\}$/mu);
  });

  it("dev, e2e and vitest turn messages on (M22 R4)", () => {
    expect(read(".env.development")).toMatch(/^VITE_FEATURE_MESSAGES=true$/mu);
    expect(read(".env.test")).toMatch(/^VITE_FEATURE_MESSAGES=true$/mu);
  });

  it("the production image turns messages on before building, paired with the server default (M22 LAUNCH)", () => {
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_MESSAGES=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_MESSAGES=\$\{VITE_FEATURE_MESSAGES\}$/mu);
    expect(repo("infra/compose.prod.yml")).toMatch(/^\s+LOFT_FEATURES_MESSAGES: \$\{LOFT_FEATURES_MESSAGES:-true\}$/mu);
  });

  it("the production image checks the built bundle", () => {
    expect(read("Dockerfile")).toContain("--filter @loft/web run check:production-bundle");
  });

  it("the production image turns perform on before building (M6 final rollout)", () => {
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_PERFORM=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_PERFORM=\$\{VITE_FEATURE_PERFORM\}$/mu);
    expect(read("Dockerfile")).toContain("--filter @loft/web run check:production-bundle");
    expect(repo("infra/compose.prod.yml")).toMatch(/^\s+LOFT_FEATURES_PERFORM: \$\{LOFT_FEATURES_PERFORM:-true\}$/mu);
  });

  it("the production image build turns voice on in the Dockerfile's build stage, before the web build (M3, R24)", () => {
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_VOICE=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_VOICE=\$\{VITE_FEATURE_VOICE\}$/mu);
  });

  it("compose.prod.yml defaults the server to the same flags the web image ships with", () => {
    const compose = repo("infra/compose.prod.yml");
    expect(compose).toMatch(/^\s+LOFT_FEATURES_VOICE: \$\{LOFT_FEATURES_VOICE:-true\}$/mu);
  });

  it("deploy.sh checks voice, perform, messages and events", () => {
    expect(repo("infra/scripts/deploy.sh")).toContain("for key in LOFT_FEATURES_VOICE LOFT_FEATURES_PERFORM LOFT_FEATURES_MESSAGES LOFT_FEATURES_STUDIO_EVENTS;");
  });

  it("no .env file sets a production flag (the image build never sees them)", () => {
    expect(repo(".dockerignore")).toMatch(/^\*\*\/\.env\.\*$/mu);
    for (const name of [".env", ".env.production", ".env.local", ".env.production.local"]) {
      expect(read(name), name).not.toMatch(/VITE_FEATURE_/u);
    }
  });
});
