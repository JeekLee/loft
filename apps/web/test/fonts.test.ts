import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

import { font } from "../src/shared/ui/tokens";

const css = readFileSync(fileURLToPath(new URL("../src/app/fonts.css", import.meta.url)), "utf8");

describe("self-hosted fonts", () => {
  it("bundles fonts from npm packages only (prod CSP font-src is self-only)", () => {
    expect(css).not.toMatch(/https?:\/\//u);
    expect(css).toContain('@import "pretendard/dist/web/variable/pretendardvariable-dynamic-subset.css";');
  });

  it("declares only the two Galmuri faces we use, woff2 only", () => {
    const families = [...css.matchAll(/font-family:\s*"?([\w ]+)"?;/gu)].map((m) => m[1]);
    expect(families).toEqual(["Galmuri11", "Galmuri9"]);
    expect(css).toContain('url("galmuri/dist/Galmuri11.woff2") format("woff2")');
    expect(css).toContain('url("galmuri/dist/Galmuri9.woff2") format("woff2")');
    expect(css).not.toMatch(/\.ttf|\.bdf/u);
    expect(css.match(/font-display: swap;/gu)).toHaveLength(2);
  });

  it("maps the font tokens: Pretendard for UI, Galmuri for identity elements", () => {
    expect(font.family.sans[0]).toBe("Pretendard Variable");
    expect(font.family.pixel[0]).toBe("Galmuri11");
    expect(font.family.tag[0]).toBe("Galmuri9");
  });
});

describe("Galmuri9 sizes", () => {
  // Galmuri9 is drawn on a 10px grid: any other size blurs it.
  it("has only multiples of 10px as tag sizes", () => {
    const tagSizes = Object.entries(font.size).filter(([key]) => key.startsWith("tag"));
    expect(tagSizes.map(([key]) => key).sort()).toEqual(["tag", "tag-lg"]);
    for (const [, [size]] of tagSizes) expect(Number.parseInt(size, 10) % 10).toBe(0);
  });

  it("DisplayName (the only Galmuri9 user) uses only the tag sizes", () => {
    const source = readFileSync(
      fileURLToPath(new URL("../src/entities/viewer/ui/DisplayName.tsx", import.meta.url)),
      "utf8",
    );
    const sizes = [...source.matchAll(/\btext-(xs|sm|base|lg|xl|[234]xl|tag(?:-lg)?)\b/gu)].map((m) => m[1]);
    expect(sizes.length).toBeGreaterThan(0);
    expect(sizes.every((size) => size === "tag" || size === "tag-lg")).toBe(true);
  });
});
