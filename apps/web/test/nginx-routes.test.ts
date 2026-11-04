import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

const file = (path: string) => readFileSync(fileURLToPath(new URL(`../${path}`, import.meta.url)), "utf8");

describe("server routes vs SPA routes", () => {
  // nginx answers `/login` with a 301 to `/login/` when a `location /login/` proxies, so the SPA
  // login page (and Spring's failure redirect `/login?error=...`) would end up on the server.
  it("nginx proxies only the OAuth2 callback under /login, not the SPA's /login", () => {
    const nginx = file("nginx.conf");
    expect(nginx).not.toMatch(/location \/login\/ \{/u);
    expect(nginx).toMatch(/location \/login\/oauth2\/ \{/u);
  });

  it("the vite dev proxy matches nginx", () => {
    const vite = file("vite.config.ts");
    expect(vite).not.toContain('"/login/":');
    expect(vite).toContain('"/login/oauth2/":');
  });
});
