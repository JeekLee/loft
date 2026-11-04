import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { color } from "../src/shared/ui/tokens";

const file = (path: string) => fileURLToPath(new URL(`../${path}`, import.meta.url));
const indexHtml = readFileSync(file("index.html"), "utf8");
const nginxConf = readFileSync(file("nginx.conf"), "utf8");

const icons = [
  "favicon.svg",
  "favicon.ico",
  "favicon-96x96.png",
  "apple-touch-icon.png",
  "web-app-manifest-192x192.png",
  "web-app-manifest-512x512.png",
];

describe("favicon and web app manifest", () => {
  it.each(icons)("ships public/%s (self-hosted, CSP self-only)", (name) => {
    expect(existsSync(file(`public/${name}`))).toBe(true);
  });

  it("links every icon, the manifest and the theme color from index.html", () => {
    expect(indexHtml).toContain('<link rel="icon" type="image/svg+xml" href="/favicon.svg" />');
    expect(indexHtml).toContain('<link rel="icon" type="image/png" href="/favicon-96x96.png" sizes="96x96" />');
    expect(indexHtml).toContain('<link rel="shortcut icon" href="/favicon.ico" />');
    expect(indexHtml).toContain('<link rel="apple-touch-icon" sizes="180x180" href="/apple-touch-icon.png" />');
    expect(indexHtml).toContain('<link rel="manifest" href="/site.webmanifest" />');
    expect(indexHtml).toContain(`<meta name="theme-color" content="${color.bg}" />`);
  });

  // The art is a circle on a transparent canvas (not full-bleed with a safe zone): an "any" icon.
  it("names the app and uses the background token in the manifest", () => {
    const manifest = JSON.parse(readFileSync(file("public/site.webmanifest"), "utf8")) as Record<string, unknown>;
    expect(manifest).toEqual({
      name: ko.app.name,
      short_name: ko.app.shortName,
      icons: [
        { src: "/web-app-manifest-192x192.png", sizes: "192x192", type: "image/png", purpose: "any" },
        { src: "/web-app-manifest-512x512.png", sizes: "512x512", type: "image/png", purpose: "any" },
      ],
      theme_color: color.bg,
      background_color: color.bg,
      display: "standalone",
      start_url: "/",
    });
  });

  it("serves the manifest as application/manifest+json (nginx:alpine has no webmanifest MIME type)", () => {
    const start = nginxConf.indexOf("location = /site.webmanifest {");
    expect(start).toBeGreaterThan(-1);
    const block = nginxConf.slice(start, nginxConf.indexOf("\n    }", start));
    expect(block).toContain("default_type application/manifest+json;");
    // A location with its own add_header drops the server-level security headers unless re-included.
    expect(block).toContain("include /etc/nginx/loft/security-headers.conf;");
  });
});
