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

describe("request body limits", () => {
  const location = (nginx: string, path: string) => {
    const start = nginx.indexOf(`location ${path} {`);
    expect(start).toBeGreaterThanOrEqual(0);
    return nginx.slice(start, nginx.indexOf("}", start));
  };

  // M5 P2: an mp3 is at most 20 MB plus a 2 MB cover; the server's multipart limits are 21 MB per file and 24 MB per
  // request, so nginx lets 25 MB through for uploads only. Everything else keeps nginx's 1 MB default.
  it("lets mp3 uploads through and keeps the default limit elsewhere", () => {
    const nginx = file("nginx.conf");
    const uploads = location(nginx, "/api/uploads");
    expect(uploads).toContain("client_max_body_size 25m;");
    expect(uploads).toContain("include /etc/nginx/loft/proxy.conf;");
    expect(location(nginx, "/api/")).not.toContain("client_max_body_size");
    expect(nginx.match(/client_max_body_size/gu)).toHaveLength(1);
    expect(file("nginx/proxy.conf")).not.toContain("client_max_body_size");
  });
});
