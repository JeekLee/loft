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

describe("Content-Security-Policy (apps/web/nginx/security-headers.conf)", () => {
  it("lets the app reach its own origin and LiveKit's signalling (wss) and HTTP probes (https)", () => {
    // livekit-client signals over wss:// and fetches https://<host>/rtc/validate after a failed connect and
    // HEAD https://<host>/ on browser online/offline. TURN/media are RTCPeerConnection, outside CSP.
    expect(csp().get("connect-src")).toEqual([
      "'self'",
      "wss://loft.jeeklee.com",
      "wss://lk.loft.jeeklee.com",
      "https://lk.loft.jeeklee.com",
    ]);
  });

  it("keeps the rest locked down", () => {
    const directives = csp();
    expect(directives.get("default-src")).toEqual(["'self'"]);
    expect(directives.get("object-src")).toEqual(["'none'"]);
    expect(directives.get("frame-ancestors")).toEqual(["'none'"]);
    expect(directives.get("script-src")).toEqual(["'self'", "https://www.youtube.com", "https://s.ytimg.com"]);
  });
});
