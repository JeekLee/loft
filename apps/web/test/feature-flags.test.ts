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
 * (M4 final review I2). M4 shipped studios and M3 voice (ruling R24): both on in the image, and compose.prod.yml
 * defaults the server to the same (deploy.sh refuses `false` in `.env.prod`). Playback ships with M5.
 */
describe("feature flags per mode", () => {
  it("ships the matched M14 bag library flags in the production image and server", () => {
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_BAG_LIBRARY=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_BAG_LIBRARY=\$\{VITE_FEATURE_BAG_LIBRARY\}$/mu);
    expect(repo("infra/compose.prod.yml")).toContain("LOFT_FEATURES_BAG_LIBRARY: ${LOFT_FEATURES_BAG_LIBRARY:-true}");
    expect(repo("apps/server/runnable/server/src/main/resources/application.yml")).toContain("bag-library: ${LOFT_FEATURES_BAG_LIBRARY:true}");
  });
  it("M12 studio management is enabled for dev/tests/e2e and shipped in production (launched 2026-11-07)", () => {
    expect(read(".env.development")).toMatch(/^VITE_FEATURE_STUDIO_MGMT=true$/mu);
    expect(read(".env.test")).toMatch(/^VITE_FEATURE_STUDIO_MGMT=true$/mu);
    expect(read("playwright.config.ts")).toContain('VITE_FEATURE_STUDIO_MGMT: "true"');
    expect(read("playwright.live.config.ts")).toContain('VITE_FEATURE_STUDIO_MGMT: "true"');
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_STUDIO_MGMT=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_STUDIO_MGMT=\$\{VITE_FEATURE_STUDIO_MGMT\}$/mu);
  });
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

  it("the production image turns playback on before the web build (M5 final rollout)", () => {
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_PLAYBACK=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_PLAYBACK=\$\{VITE_FEATURE_PLAYBACK\}$/mu);
    expect(read("Dockerfile")).toContain("--filter @loft/web run check:production-bundle");
  });

  it("the production image turns perform on before building (M6 final rollout)", () => {
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_PERFORM=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_PERFORM=\$\{VITE_FEATURE_PERFORM\}$/mu);
    expect(repo("infra/compose.prod.yml")).toMatch(/^\s+LOFT_FEATURES_PERFORM: \$\{LOFT_FEATURES_PERFORM:-true\}$/mu);
  });

  it("the production image build turns studios on in the Dockerfile's build stage, before the web build", () => {
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_STUDIOS=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_STUDIOS=\$\{VITE_FEATURE_STUDIOS\}$/mu);
  });

  it("the production image build turns voice on in the Dockerfile's build stage, before the web build (M3, R24)", () => {
    expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_VOICE=true$/mu);
    expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_VOICE=\$\{VITE_FEATURE_VOICE\}$/mu);
  });

  it("compose.prod.yml defaults the server to the same flags the web image ships with", () => {
    const compose = repo("infra/compose.prod.yml");
    expect(compose).toMatch(/^\s+LOFT_FEATURES_STUDIOS: \$\{LOFT_FEATURES_STUDIOS:-true\}$/mu);
    expect(compose).toMatch(/^\s+LOFT_FEATURES_VOICE: \$\{LOFT_FEATURES_VOICE:-true\}$/mu);
  });

  it("deploy.sh refuses an .env.prod that turns studios, voice, playback or perform off (the web image has them on)", () => {
    expect(repo("infra/scripts/deploy.sh")).toMatch(/^for key in LOFT_FEATURES_STUDIOS LOFT_FEATURES_VOICE LOFT_FEATURES_PLAYBACK LOFT_FEATURES_PERFORM LOFT_FEATURES_BAG_LIBRARY LOFT_FEATURES_FRIENDS LOFT_FEATURES_STUDIO_PLAYLIST LOFT_FEATURES_STUDIO_DESIGNS LOFT_FEATURES_STUDIO_NOTICES LOFT_FEATURES_NOTIFICATIONS; do$/mu);
  });

  it("no .env file sets a production flag (the image build never sees them)", () => {
    expect(repo(".dockerignore")).toMatch(/^\*\*\/\.env\.\*$/mu);
    for (const name of [".env", ".env.production", ".env.local", ".env.production.local"]) {
      expect(read(name), name).not.toMatch(/VITE_FEATURE_/u);
    }
  });
});

it("M16 friends ship matched production flags and remain enabled in dev/test", () => {
  expect(read(".env.development")).toMatch(/^VITE_FEATURE_FRIENDS=true$/mu);
  expect(read(".env.test")).toMatch(/^VITE_FEATURE_FRIENDS=true$/mu);
  expect(read("playwright.config.ts")).toContain('VITE_FEATURE_FRIENDS: "true"');
  expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_FRIENDS=true$/mu);
  expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_FRIENDS=\$\{VITE_FEATURE_FRIENDS\}$/mu);
  expect(repo("infra/compose.prod.yml")).toContain("LOFT_FEATURES_FRIENDS: ${LOFT_FEATURES_FRIENDS:-true}");
  expect(repo("apps/server/runnable/server/src/main/resources/application.yml")).toContain("friends: ${LOFT_FEATURES_FRIENDS:true}");
});

it("M17 studio playlist ship matched production flags and remain enabled in dev/test", () => {
  expect(read(".env.development")).toMatch(/^VITE_FEATURE_STUDIO_PLAYLIST=true$/mu);
  expect(read(".env.test")).toMatch(/^VITE_FEATURE_STUDIO_PLAYLIST=true$/mu);
  expect(read("playwright.config.ts")).toContain('VITE_FEATURE_STUDIO_PLAYLIST: "true"');
  expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_STUDIO_PLAYLIST=true$/mu);
  expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_STUDIO_PLAYLIST=\$\{VITE_FEATURE_STUDIO_PLAYLIST\}$/mu);
  expect(repo("infra/compose.prod.yml")).toContain("LOFT_FEATURES_STUDIO_PLAYLIST: ${LOFT_FEATURES_STUDIO_PLAYLIST:-true}");
  expect(repo("apps/server/runnable/server/src/main/resources/application.yml")).toContain("studio-playlist: ${LOFT_FEATURES_STUDIO_PLAYLIST:true}");
});

it("M18 studio designs ship matched production flags and remain enabled in dev/test", () => {
  expect(read(".env.development")).toMatch(/^VITE_FEATURE_STUDIO_DESIGNS=true$/mu);
  expect(read(".env.test")).toMatch(/^VITE_FEATURE_STUDIO_DESIGNS=true$/mu);
  expect(read("src/shared/config/client-env.ts")).toContain('studioDesigns: raw.VITE_FEATURE_STUDIO_DESIGNS === "true"');
  expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_STUDIO_DESIGNS=true$/mu);
  expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_STUDIO_DESIGNS=\$\{VITE_FEATURE_STUDIO_DESIGNS\}$/mu);
  expect(repo("infra/compose.prod.yml")).toContain("LOFT_FEATURES_STUDIO_DESIGNS: ${LOFT_FEATURES_STUDIO_DESIGNS:-true}");
  expect(repo("apps/server/runnable/server/src/main/resources/application.yml")).toContain("studio-designs: ${LOFT_FEATURES_STUDIO_DESIGNS:true}");
});

it("M19 studio notices ship matched production flags and remain enabled in dev/test", () => {
  expect(read(".env.development")).toMatch(/^VITE_FEATURE_STUDIO_NOTICES=true$/mu);
  expect(read(".env.test")).toMatch(/^VITE_FEATURE_STUDIO_NOTICES=true$/mu);
  expect(read("src/shared/config/client-env.ts")).toContain('studioNotices: raw.VITE_FEATURE_STUDIO_NOTICES === "true"');
  expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_STUDIO_NOTICES=true$/mu);
  expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_STUDIO_NOTICES=\$\{VITE_FEATURE_STUDIO_NOTICES\}$/mu);
  expect(repo("infra/compose.prod.yml")).toContain("LOFT_FEATURES_STUDIO_NOTICES: ${LOFT_FEATURES_STUDIO_NOTICES:-true}");
  expect(repo("apps/server/runnable/server/src/main/resources/application.yml")).toContain("studio-notices: ${LOFT_FEATURES_STUDIO_NOTICES:true}");
});

it("M20 notifications ship matched production flags and remain enabled in dev/test", () => {
  expect(read(".env.development")).toMatch(/^VITE_FEATURE_NOTIFICATIONS=true$/mu);
  expect(read(".env.test")).toMatch(/^VITE_FEATURE_NOTIFICATIONS=true$/mu);
  expect(read("src/shared/config/client-env.ts")).toContain('notifications: raw.VITE_FEATURE_NOTIFICATIONS === "true"');
  expect(buildStageBeforeBuild()).toMatch(/^ARG VITE_FEATURE_NOTIFICATIONS=true$/mu);
  expect(buildStageBeforeBuild()).toMatch(/^ENV VITE_FEATURE_NOTIFICATIONS=\$\{VITE_FEATURE_NOTIFICATIONS\}$/mu);
  expect(repo("infra/compose.prod.yml")).toContain("LOFT_FEATURES_NOTIFICATIONS: ${LOFT_FEATURES_NOTIFICATIONS:-true}");
  expect(repo("apps/server/runnable/server/src/main/resources/application.yml")).toContain("notifications: ${LOFT_FEATURES_NOTIFICATIONS:true}");
});
