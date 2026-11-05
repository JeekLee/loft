import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

const conf = readFileSync(fileURLToPath(new URL("../nginx/security-headers.conf", import.meta.url)), "utf8");

/** The directives of the one Content-Security-Policy header nginx sends, by name. */
function csp(): Map<string, string[]> {
  const match = /add_header Content-Security-Policy "([^"]+)" always;/u.exec(conf);
  expect(match).not.toBeNull();
  const directives = new Map<string, string[]>();
  for (const part of (match?.[1] ?? "").split(";")) {
    const [name, ...sources] = part.trim().split(/\s+/u);
    if (name) directives.set(name, sources);
  }
  return directives;
}

/**
 * Uploaded mp3s and covers (M5 P3): object-scoped read PARs on OCI Object Storage's namespace host. P3 measured that it
 * answers GET, Range GET and the preflight with `Access-Control-Allow-Origin: *`, so the `<audio crossorigin=anonymous>`
 * that feeds Web Audio plays it directly; exactly this origin (the server's `OciObjectStore` builds URLs on it).
 */
const MEDIA_ORIGIN = "https://ax4yxkqaarae.objectstorage.ap-chuncheon-1.oci.customer-oci.com";

describe("Content-Security-Policy (apps/web/nginx/security-headers.conf)", () => {
  it("lets the app reach its own origin, LiveKit's signalling (wss) and HTTP probes (https), and the media host", () => {
    // livekit-client signals over wss:// and fetches https://<host>/rtc/validate after a failed connect and
    // HEAD https://<host>/ on browser online/offline. TURN/media are RTCPeerConnection, outside CSP.
    expect(csp().get("connect-src")).toEqual([
      "'self'",
      "wss://loft.jeeklee.com",
      "wss://lk.loft.jeeklee.com",
      "https://lk.loft.jeeklee.com",
      MEDIA_ORIGIN,
    ]);
  });

  it("plays uploads and shows covers from the OCI media host only", () => {
    const directives = csp();
    expect(directives.get("media-src")).toEqual(["'self'", "blob:", MEDIA_ORIGIN]);
    expect(directives.get("img-src")).toEqual(["'self'", "data:", "blob:", "https://i.ytimg.com", "https://i1.sndcdn.com", MEDIA_ORIGIN]);
  });

  it("allows the YouTube and SoundCloud API scripts and their official players only", () => {
    const directives = csp();
    // iframe_api and the www-widgetapi.js it loads are both on www.youtube.com (checked 2026-11-05).
    expect(directives.get("script-src")).toEqual(["'self'", "https://www.youtube.com", "https://w.soundcloud.com"]);
    // The player is built with host www.youtube-nocookie.com (features/playback-player, queue-add preview).
    expect(directives.get("frame-src")).toEqual(["https://www.youtube-nocookie.com", "https://w.soundcloud.com"]);
  });

  it("keeps the rest locked down", () => {
    const directives = csp();
    expect(directives.get("default-src")).toEqual(["'self'"]);
    expect(directives.get("object-src")).toEqual(["'none'"]);
    expect(directives.get("frame-ancestors")).toEqual(["'none'"]);
    expect(directives.get("style-src")).toEqual(["'self'", "'unsafe-inline'"]);
    expect(directives.get("font-src")).toEqual(["'self'", "data:"]);
    expect(directives.get("worker-src")).toEqual(["'self'", "blob:"]);
    expect(directives.get("base-uri")).toEqual(["'self'"]);
    expect(directives.get("form-action")).toEqual(["'self'"]);
  });
});
