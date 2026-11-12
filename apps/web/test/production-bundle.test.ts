import { spawnSync } from "node:child_process";
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

const checker = fileURLToPath(new URL("../scripts/check-production-bundle.mjs", import.meta.url));

function check(env: string, inPreload = false, shell = true) {
  const dir = mkdtempSync(path.join(tmpdir(), "loft-bundle-"));
  try {
    mkdirSync(path.join(dir, "assets"));
    writeFileSync(path.join(dir, "index.html"), '<script type="module" src="/assets/index-test.js"></script>' +
      (inPreload ? '<link rel="modulepreload" href="/assets/shared-test.js">' : ''));
    writeFileSync(path.join(dir, "assets/index-test.js"), inPreload ? '' : `const env={${env}};`);
    if (inPreload) writeFileSync(path.join(dir, "assets/shared-test.js"), `const env={${env}};`);
    writeFileSync(path.join(dir, "assets/shell.js"), shell ? 'const surfaces="data-shell-hud data-shell-controls inventory-window-marker settings-window-content";' : "");
    return spawnSync(process.execPath, [checker, dir], { encoding: "utf8" });
  } finally { rmSync(dir, { recursive: true }); }
}

describe("production built-bundle flag smoke", () => {
  const shipped = 'VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIOS:"true",VITE_FEATURE_VOICE:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_FRIENDS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIO_NOTICES:"true"';
  it("accepts the shipped perform bundle", () => {
    expect(check(shipped).status).toBe(0);
  });
  it("checks Vite shared chunks preloaded by the entry, including perform", () => {
    expect(check(shipped, true).status).toBe(0);
    expect(check(shipped.replace('VITE_FEATURE_PERFORM:"true"', 'VITE_FEATURE_PERFORM:"false"'), true).status).toBe(1);
  });
  it("rejects an image bundle missing the new shell and windows", () => {
    const result = check(shipped, false, false);
    expect(result.status).toBe(1);
    expect(result.stderr).toContain("shipped UI surface");
  });
  it.each(["__loftPerformTest", "__loftPerform", "__loftTraceEvent"])(
    "rejects dev-only hook %s in emitted chunks", (hook) => {
      expect(check(`${shipped},hook:"${hook}"`, true).status).toBe(1);
    },
  );
  it.each([shipped.replace('VITE_FEATURE_PLAYBACK:"true"', 'VITE_FEATURE_PLAYBACK:"false"'),
    shipped.replace(',VITE_FEATURE_PLAYBACK:"true"', ''), shipped.replace('VITE_FEATURE_PERFORM:"true"', 'VITE_FEATURE_PERFORM:"false"'),
    shipped.replace(',VITE_FEATURE_PERFORM:"true"', ''), shipped.replace('VITE_FEATURE_BAG_LIBRARY:"true"', 'VITE_FEATURE_BAG_LIBRARY:"false"'),
    shipped.replace(',VITE_FEATURE_BAG_LIBRARY:"true"', '')])(
    "rejects a bundle with incorrect shipped flags: %s", (env) => {
      const result = check(env);
      expect(result.status).toBe(1);
      expect(result.stderr).toContain("production bundle");
    },
  );
});

it.each(['false', 'yes', '', undefined])("rejects friends flag %s in entry and preload", (value) => {
  const base = 'VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIOS:"true",VITE_FEATURE_VOICE:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true",VITE_FEATURE_STUDIO_DESIGNS:"true"';
  const env = value === undefined ? base : `${base},VITE_FEATURE_FRIENDS:"${value}"`;
  for (const preload of [false, true]) {
    const result = check(env, preload);
    expect(result.status).toBe(1);
    expect(result.stderr).toContain("FRIENDS must be on");
  }
});

it.each(['false', 'yes', '', undefined])("rejects studio playlist flag %s in entry and preload", (value) => {
  const base = 'VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIOS:"true",VITE_FEATURE_VOICE:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_FRIENDS:"true"';
  const env = value === undefined ? base : `${base},VITE_FEATURE_STUDIO_PLAYLIST:"${value}"`;
  for (const preload of [false, true]) {
    const result = check(env, preload);
    expect(result.status).toBe(1);
    expect(result.stderr).toContain("STUDIO_PLAYLIST must be on");
  }
});

it.each(['false', 'yes', '', undefined])("rejects studio designs flag %s in entry and preload", (value) => {
  const base = 'VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIOS:"true",VITE_FEATURE_VOICE:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_FRIENDS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true"';
  const env = value === undefined ? base : `${base},VITE_FEATURE_STUDIO_DESIGNS:"${value}"`;
  for (const preload of [false, true]) {
    const result = check(env, preload);
    expect(result.status).toBe(1);
    expect(result.stderr).toContain("STUDIO_DESIGNS must be on");
  }
});

it.each(['false', 'yes', '', undefined])("rejects studio notices flag %s in entry and preload", (value) => {
  const base = 'VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIOS:"true",VITE_FEATURE_VOICE:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_FRIENDS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true"';
  const env = value === undefined ? base : `${base},VITE_FEATURE_STUDIO_NOTICES:"${value}"`;
  for (const preload of [false, true]) {
    const result = check(env, preload);
    expect(result.status).toBe(1);
    expect(result.stderr).toContain("STUDIO_NOTICES must be on");
  }
});

it.each(['false', 'yes', '', undefined])("rejects notifications flag %s in entry and preload", (value) => {
  const base = 'VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIOS:"true",VITE_FEATURE_VOICE:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_FRIENDS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true"';
  const env = value === undefined ? base : `${base},VITE_FEATURE_NOTIFICATIONS:"${value}"`;
  for (const preload of [false, true]) {
    const result = check(env, preload);
    expect(result.status).toBe(1);
    expect(result.stderr).toContain("NOTIFICATIONS must be on");
  }
});
