import { readFileSync, readdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";
import { parse } from "postcss";

import { font } from "../src/shared/ui/tokens";

const css = readFileSync(fileURLToPath(new URL("../src/app/fonts.css", import.meta.url)), "utf8");
const pixelCss = readFileSync(fileURLToPath(new URL("../src/app/fonts/loft-pixel.css", import.meta.url)), "utf8");

describe("self-hosted fonts", () => {
  it("bundles fonts from npm packages only (prod CSP font-src is self-only)", () => {
    expect(css).not.toMatch(/https?:\/\//u);
    expect(pixelCss).not.toMatch(/https?:\/\//u);
    expect(css).toContain('@import "pretendard/dist/web/variable/pretendardvariable-dynamic-subset.css";');
    expect(css).toContain('@import "./fonts/loft-pixel.css";');
  });

  it("declares only the two pixel faces we use (each split in two, test/pixel-fonts.test.ts), woff2 only", () => {
    const families = [...pixelCss.matchAll(/font-family:\s*"?([\w ]+)"?;/gu)].map((m) => m[1]);
    expect(families).toEqual(["Loft Pixel 11", "Loft Pixel 11", "Loft Pixel 9", "Loft Pixel 9"]);
    expect([...pixelCss.matchAll(/src: url\("([^"]+)"\) format\("woff2"\);/gu)].map((m) => m[1])).toEqual([
      "./LoftPixel11.primary.woff2", "./LoftPixel11.secondary.woff2", "./LoftPixel9.primary.woff2", "./LoftPixel9.secondary.woff2",
    ]);
    expect(css + pixelCss).not.toMatch(/\.ttf|\.bdf|galmuri\/dist/u);
    expect(css).not.toMatch(/@font-face/u);
    expect(pixelCss.match(/font-display: swap;/gu)).toHaveLength(4);
  });

  it("maps Pretendard to DOM UI and reserves pixel tokens for logo/canvas", () => {
    expect(font.family.sans[0]).toBe("Pretendard Variable");
    expect(font.family.pixel[0]).toBe('"Loft Pixel 11"');
    expect(font.family.tag[0]).toBe('"Loft Pixel 9"');
  });
});

describe("display-name size scale", () => {
  // Keep the existing name-label scale while changing only its font.
  it("has only multiples of 10px as tag sizes", () => {
    const tagSizes = Object.entries(font.size).filter(([key]) => key.startsWith("tag"));
    expect(tagSizes.map(([key]) => key).sort()).toEqual(["tag", "tag-lg"]);
    for (const [, [size]] of tagSizes) expect(Number.parseInt(size, 10) % 10).toBe(0);
  });

  it("DisplayName retains the existing tag sizes", () => {
    const source = readFileSync(
      fileURLToPath(new URL("../src/entities/viewer/ui/DisplayName.tsx", import.meta.url)),
      "utf8",
    );
    const sizes = [...source.matchAll(/\btext-(xs|sm|base|lg|xl|[234]xl|tag(?:-lg)?)\b/gu)].map((m) => m[1]);
    expect(sizes.length).toBeGreaterThan(0);
    expect(sizes.every((size) => size === "tag" || size === "tag-lg")).toBe(true);
  });
});


describe("DOM typography policy", () => {
  const root = fileURLToPath(new URL("../src/", import.meta.url));
  // Exact modules only: canvas renderer, logo and font token definitions.
  const allowed = new Set([
    "widgets/world-map/ui/engine.ts",
    "widgets/world-map/model/pixel-glyphs.ts",
    "widgets/world-map/model/pixel-glyphs.test.ts",
    "shared/ui/wordmark/Wordmark.tsx",
    "shared/ui/tokens/font.ts",
  ]);
  const pixelReference = /\bfont-(?:pixel|tag)\b|\b(?:family|fontFamily)\s*(?:\.\s*(?:pixel|tag)\b|\[\s*["']?(?:pixel|tag)["']?\s*\])|Galmuri|Loft ?Pixel/iu;

  const violatesPolicy = (path: string, source: string) => {
    if (allowed.has(path)) return false;
    if (path === "app/fonts.css" || path === "app/fonts/loft-pixel.css") {
      const stylesheet = parse(source);
      stylesheet.walkComments(comment => { comment.remove(); });
      // Exempt declarations directly inside @font-face, never sibling DOM rules.
      stylesheet.walkDecls(declaration => {
        if (declaration.parent?.type === "atrule" && declaration.parent.name.toLowerCase() === "font-face") {
          declaration.remove();
        }
      });
      return pixelReference.test(stylesheet.toString());
    }
    return pixelReference.test(source);
  };

  it("rejects pixel font classes, tokens and literal faces outside canvas/logo modules", () => {
    const violations = readdirSync(root, { recursive: true, encoding: "utf8" })
      .filter(path => /\.(?:tsx?|css)$/u.test(path))
      .filter(path => violatesPolicy(path, readFileSync(`${root}/${path}`, "utf8")));
    expect(violations).toEqual([]);
  });

  it.each([
    '<h1 className="font-pixel">', '<span className="font-tag">',
    'font.family.pixel.join(",")', 'tokens.font.family.tag',
    'font.family["pixel"]', 'font-family: "Galmuri11"', 'font-family: "Loft Pixel 9"', 'LoftPixel11',
  ])("recognizes forbidden DOM reference %s", source => {
    expect(pixelReference.test(source)).toBe(true);
  });

  it.each([
    { context: "stylesheet", path: "widgets/example/ui/heading.css", source: '.heading { font-family: theme("fontFamily.pixel"); }' },
    { context: "style string", path: "widgets/example/ui/Heading.tsx", source: 'const style = `.heading { font-family: theme("fontFamily.tag"); }`;' },
    { context: "custom property", path: "widgets/world-layout/ui/phone-shell.css", source: ':root { --phone-heading-font: theme("fontFamily.pixel"); }' },
    { context: "bracketed theme token", path: "widgets/example/ui/heading.css", source: ".heading { font-family: theme('fontFamily[tag]'); }" },
    { context: "DOM selector in font declaration stylesheet", path: "app/fonts.css", source: `${css}\n.heading { font-family: "Galmuri11"; }` },
    { context: "DOM selector in generated pixel stylesheet", path: "app/fonts/loft-pixel.css", source: `${pixelCss}\n.heading { font-family: "Loft Pixel 11"; }` },
    { context: "custom property in font declaration stylesheet", path: "app/fonts.css", source: `${css}\n:root { --heading: theme("fontFamily.tag"); }` },
  ])("rejects forbidden $context fixture", ({ path, source }) => {
    expect(violatesPolicy(path, source)).toBe(true);
  });

  it("allows only the font-face declarations in fonts.css and the generated pixel stylesheet", () => {
    expect(violatesPolicy("app/fonts.css", css)).toBe(false);
    expect(violatesPolicy("app/fonts/loft-pixel.css", pixelCss)).toBe(false);
  });
});
