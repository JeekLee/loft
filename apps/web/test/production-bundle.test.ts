import { spawnSync } from "node:child_process";
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

const checker = fileURLToPath(new URL("../scripts/check-production-bundle.mjs", import.meta.url));

function check(env: string, inPreload = false, shell = true, worker: "loaded" | "unreferenced" | "missing" = "loaded") {
  const dir = mkdtempSync(path.join(tmpdir(), "loft-bundle-"));
  try {
    mkdirSync(path.join(dir, "assets"));
    writeFileSync(path.join(dir, "index.html"), '<script type="module" src="/assets/index-test.js"></script>' +
      (inPreload ? '<link rel="modulepreload" href="/assets/shared-test.js">' : ''));
    writeFileSync(path.join(dir, "assets/index-test.js"), inPreload ? '' : `const env={${env}};`);
    if (inPreload) writeFileSync(path.join(dir, "assets/shared-test.js"), `const env={${env}};`);
    writeFileSync(path.join(dir, "assets/shell.js"), (shell ? 'const surfaces="data-shell-hud data-shell-controls inventory-window-marker settings-window-content";' : "") +
      (worker === "loaded" ? 'new Worker(new URL("/assets/audio-decoder.worker-Ab1.js",import.meta.url),{type:"module"});' : ""));
    if (worker !== "missing") writeFileSync(path.join(dir, "assets/audio-decoder.worker-Ab1.js"), "const d=new AudioDecoder({});");
    return spawnSync(process.execPath, [checker, dir], { encoding: "utf8" });
  } finally { rmSync(dir, { recursive: true }); }
}

describe("production built-bundle flag smoke", () => {
  const shipped = 'VITE_FEATURE_VOICE:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_MESSAGES:"true",VITE_FEATURE_STUDIO_EVENTS:"true",VITE_FEATURE_STUDIO_NEON:"true",events:"/api/gatherings"';
  it("accepts neon off as an independent kill switch", () => {
    expect(check(shipped.replace('VITE_FEATURE_STUDIO_NEON:"true"', 'VITE_FEATURE_STUDIO_NEON:"false"')).status).toBe(0);
  });
  it.each(["false", "yes", ""])("rejects studio events %s", (value) => {
    expect(check(shipped.replace('VITE_FEATURE_STUDIO_EVENTS:"true"', `VITE_FEATURE_STUDIO_EVENTS:"${value}"`)).status).toBe(1);
  });
  it("rejects a bundle without the events flag", () => {
    expect(check(shipped.replace(',VITE_FEATURE_STUDIO_EVENTS:"true"', '')).status).toBe(1);
  });
  it.each(['VITE_FEATURE_STUDIO_NEON:"yes"', 'VITE_FEATURE_STUDIO_NEON:""', ''])(
    "rejects missing or invalid neon configuration: %s", (value) => {
      expect(check(shipped.replace('VITE_FEATURE_STUDIO_NEON:"true"', value)).status).toBe(1);
    },
  );
  it("requires the events client code", () => {
    expect(check(shipped.replace('/api/gatherings', '')).status).toBe(1);
  });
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
  it.each([["missing", "must be emitted"], ["unreferenced", "must be loaded by an emitted chunk"]] as const)(
    "rejects an image whose decoder worker is %s (M21 P3, KI-063)", (worker, message) => {
      const result = check(shipped, false, true, worker);
      expect(result.status).toBe(1);
      expect(result.stderr).toContain(message);
    },
  );
  it.each(["__loftPerformTest", "__loftPerform", "__loftTraceEvent", "__loftAnchorMoves", "__loftCalibration",
    "__loftTestScriptReceiver", "__loftTestLateScriptReceiver"])(
    "rejects dev-only hook %s in emitted chunks", (hook) => {
      const result = check(`${shipped},hook:"${hook}"`, true);
      expect(result.status).toBe(1);
      expect(result.stderr).toContain(`dev hook ${hook} must be absent`);
    },
  );
  it.each([shipped.replace('VITE_FEATURE_PERFORM:"true"', 'VITE_FEATURE_PERFORM:"false"'),
    shipped.replace(',VITE_FEATURE_PERFORM:"true"', ''),
    shipped.replace('VITE_FEATURE_MESSAGES:"true"', 'VITE_FEATURE_MESSAGES:"false"'),
    shipped.replace(',VITE_FEATURE_MESSAGES:"true"', '')])(
    "rejects a bundle with incorrect shipped flags: %s", (env) => {
      const result = check(env);
      expect(result.status).toBe(1);
      expect(result.stderr).toContain("production bundle");
    },
  );
});
