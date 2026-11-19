import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";

// Check the emitted entry and its preloaded shared chunks. Source env files and Docker ARG
// output alone cannot prove what Vite actually shipped (.dockerignore excludes every .env.*).
const dist = path.resolve(process.argv[2] ?? "dist");
try {
  const html = readFileSync(path.join(dist, "index.html"), "utf8");
  const entry = html.match(/<script\b[^>]*\bsrc="(\/assets\/[^"?]+\.js)"/u)?.[1];
  if (!entry) throw new Error("no emitted entry chunk");
  const preloads = [...html.matchAll(/<link\b(?=[^>]*\brel="modulepreload")[^>]*\bhref="(\/assets\/[^"?]+\.js)"/gu)]
    .map((match) => match[1]);
  const bundle = [entry, ...preloads].map((asset) => readFileSync(path.join(dist, asset.slice(1)), "utf8")).join("\n");
  const enabled = (flag) => new RegExp(`${flag}:["'\x60]true["'\x60]`, "u").test(bundle);
  for (const flag of ["VOICE", "PERFORM", "MESSAGES", "STUDIO_EVENTS"]) {
    if (!enabled(`VITE_FEATURE_${flag}`)) throw new Error(`${flag} must be on`);
  }
  // Neon may be disabled without disabling the launched events feature.
  if (!/VITE_FEATURE_STUDIO_NEON:["'\x60](true|false)["'\x60]/u.test(bundle)) throw new Error("STUDIO_NEON must be true or false");
  const scriptFiles = readdirSync(path.join(dist, "assets"), { recursive: true }).filter((asset) => asset.endsWith(".js"));
  const allScripts = scriptFiles.map((asset) => readFileSync(path.join(dist, "assets", asset), "utf8")).join("\n");
  if (!allScripts.includes("/api/gatherings")) throw new Error("studio events client must be present");
  // M21 P3 (ADR-0017, KI-063): the ring and the precise mp3 decoders run in this worker. Without it they fall back to a
  // main-thread decoder that falls below real time on a busy page, so the image must ship it and load it.
  const decoderWorker = scriptFiles.find((asset) => /(^|\/)audio-decoder\.worker-[^/]+\.js$/u.test(asset));
  if (!decoderWorker) throw new Error("decoder worker asset audio-decoder.worker-*.js must be emitted");
  if (!readFileSync(path.join(dist, "assets", decoderWorker), "utf8").includes("AudioDecoder")) throw new Error(`decoder worker ${decoderWorker} must decode`);
  const workerName = path.basename(decoderWorker);
  if (!scriptFiles.some((asset) => asset !== decoderWorker && readFileSync(path.join(dist, "assets", asset), "utf8").includes(workerName))) {
    throw new Error(`decoder worker ${workerName} must be loaded by an emitted chunk`);
  }
  // Only hooks gated by the build-time IS_PRODUCTION_BUILD constant are tree-shaken and can be checked here. Hooks
  // gated at run time by `clientEnv.isDev`/`isProduction` (`window.__LOFT_E2E__` with mapView/mapStatus/worldState,
  // `window.__loftPlayback` with decoderThread, `window.__loftVoice`) ship as dead code that never installs in
  // production; this check does not cover them (M21 ruling T6), so "dev hooks absent" below means the listed ones only.
  for (const hook of ["__loftPerformTest", "__loftPerform", "__loftTraceEvent", "__loftAnchorMoves", "__loftCalibration",
    "__loftTestScriptReceiver", "__loftTestLateScriptReceiver"]) {
    if (allScripts.includes(hook)) throw new Error(`dev hook ${hook} must be absent`);
  }
  for (const surface of ["data-shell-hud", "data-shell-controls", "inventory-window-marker", "settings-window-content"]) {
    if (!allScripts.includes(surface)) throw new Error(`shipped UI surface ${surface} must be present`);
  }
  console.log("production bundle: voice/perform/messages/events on; neon independently configured; HUD/settings/inventory and the decoder worker shipped; build-time-gated dev hooks absent");
} catch (error) {
  console.error(`production bundle: ${error instanceof Error ? error.message : String(error)}`);
  process.exitCode = 1;
}
