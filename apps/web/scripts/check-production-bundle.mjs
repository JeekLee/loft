import { readFileSync } from "node:fs";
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
  for (const flag of ["STUDIOS", "VOICE", "PLAYBACK"]) {
    if (!enabled(`VITE_FEATURE_${flag}`)) throw new Error(`${flag} must be on`);
  }
  if (enabled("VITE_FEATURE_PERFORM")) throw new Error("PERFORM must stay off");
  console.log("production bundle: studios/voice/playback on; perform off");
} catch (error) {
  console.error(`production bundle: ${error instanceof Error ? error.message : String(error)}`);
  process.exitCode = 1;
}
