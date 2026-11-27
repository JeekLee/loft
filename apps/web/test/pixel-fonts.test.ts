import { createHash } from "node:crypto";
import { globSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { create, type Font } from "fontkit";
import { parse } from "postcss";
import { describe, expect, it } from "vitest";

/**
 * TD-003 (ruling D1): Galmuri11/9 are split per family into a primary and a secondary woff2 by
 * `scripts/subset-pixel-fonts.py`. Nothing may be lost: the two cmaps partition the original cmap, every glyph keeps
 * its outline and advance, the CSS ranges are disjoint and match the files, and every app string sits in the primary.
 */
const web = fileURLToPath(new URL("..", import.meta.url));
const fontsDir = `${web}/src/app/fonts`;
type Config = {
  families: { source: string; family: string; name: string }[];
  sources: string[];
  excludeSources: string[];
  primaryRanges: { from: string; to: string }[];
  primaryText: { text: string }[];
};
type Manifest = { families: { family: string; source: string; sourceSha256: string; files: { file: string; sha256: string }[] }[] };
const config = JSON.parse(readFileSync(`${fontsDir}/subset.config.json`, "utf8")) as Config;
const manifest = JSON.parse(readFileSync(`${fontsDir}/manifest.json`, "utf8")) as Manifest;
const css = readFileSync(`${fontsDir}/loft-pixel.css`, "utf8");

const sha256 = (data: Buffer) => createHash("sha256").update(data).digest("hex");
const open = (path: string) => create(readFileSync(path)) as Font;
/** fontkit lists the format-4 end sentinel U+FFFF (a noncharacter) as a character; it is no glyph of the font. */
const cmapOf = (font: Font) => font.characterSet.filter(cp => cp !== 0xffff);
const regenerate = "run `uv run scripts/subset-pixel-fonts.py` in apps/web";

/** `U+20-7E, U+B7` → code points (the fonts end at U+FFFD, so expanding is cheap). */
function rangeSet(value: string): Set<number> {
  const out = new Set<number>();
  for (const part of value.split(",").map(s => s.trim())) {
    const match = /^U\+([0-9A-F]+)(?:-([0-9A-F]+))?$/iu.exec(part);
    if (!match?.[1]) throw new Error(`unsupported unicode-range part ${part}`);
    const from = Number.parseInt(match[1], 16);
    const to = match[2] ? Number.parseInt(match[2], 16) : from;
    for (let cp = from; cp <= to; cp++) out.add(cp);
  }
  return out;
}

/** The 2,350 KS X 1001 Hangul syllables (EUC-KR rows 0xB0–0xC8, cells 0xA1–0xFE). */
function ksx1001Hangul(): Set<number> {
  const decoder = new TextDecoder("euc-kr");
  const out = new Set<number>();
  for (let lead = 0xb0; lead <= 0xc8; lead++) {
    for (let trail = 0xa1; trail <= 0xfe; trail++) out.add(decoder.decode(new Uint8Array([lead, trail])).codePointAt(0)!);
  }
  return out;
}

/** Every character of the configured sources: i18n strings and the modules whose text renders in the pixel font. */
function sourceCharacters(): Set<number> {
  const exclude = config.excludeSources.map(pattern => new RegExp(`${pattern.split("/").at(-1)!.replaceAll(".", "\\.").replace("*", ".*")}$`, "u"));
  const files = config.sources.flatMap(pattern => globSync(pattern, { cwd: web })).filter(path => !exclude.some(re => re.test(path)));
  expect(files.length).toBeGreaterThan(0);
  const out = new Set<number>();
  for (const path of files) for (const ch of readFileSync(`${web}/${path}`, "utf8")) out.add(ch.codePointAt(0)!);
  return out;
}

type Face = { family: string; file: string; display: string; weight: string; style: string; range: Set<number> };
const faces: Face[] = [];
parse(css).walkAtRules("font-face", rule => {
  const decl = (prop: string) => {
    let value = "";
    rule.walkDecls(prop, d => { value = d.value; });
    return value;
  };
  faces.push({
    family: decl("font-family").replaceAll('"', ""),
    file: /url\("\.\/([^"]+)"\)/u.exec(decl("src"))?.[1] ?? "",
    display: decl("font-display"), weight: decl("font-weight"), style: decl("font-style"),
    range: rangeSet(decl("unicode-range")),
  });
});

describe("pixel font split (TD-003)", () => {
  const sources = sourceCharacters();

  it("declares two faces per family, woff2 from this directory, swap like the other faces", () => {
    expect(faces.map(f => [f.family, f.file])).toEqual(config.families.flatMap(f => [
      [f.family, `${f.name}.primary.woff2`], [f.family, `${f.name}.secondary.woff2`],
    ]));
    for (const face of faces) expect([face.display, face.weight, face.style]).toEqual(["swap", "400", "normal"]);
  });

  for (const family of config.families) {
    describe(family.family, () => {
      const sourcePath = fileURLToPath(import.meta.resolve(family.source));
      const entry = manifest.families.find(f => f.family === family.family)!;
      const original = open(sourcePath);
      const originalSet = new Set(cmapOf(original));
      const [primaryFace, secondaryFace] = faces.filter(f => f.family === family.family) as [Face, Face];
      const primary = open(`${fontsDir}/${primaryFace.file}`);
      const secondary = open(`${fontsDir}/${secondaryFace.file}`);

      it("was generated from the installed galmuri package and is committed as generated", () => {
        expect(sha256(readFileSync(sourcePath)), regenerate).toBe(entry.sourceSha256);
        for (const { file, sha256: hash } of entry.files) expect(sha256(readFileSync(`${fontsDir}/${file}`)), `${file}: ${regenerate}`).toBe(hash);
      });

      it("partitions the original cmap: no code point lost, none in both files", () => {
        const a = new Set(cmapOf(primary));
        const b = new Set(cmapOf(secondary));
        expect([...a].filter(cp => b.has(cp))).toEqual([]);
        expect(a.size + b.size).toBe(originalSet.size);
        expect([...originalSet].filter(cp => !a.has(cp) && !b.has(cp))).toEqual([]);
      });

      // fontkit lazily decompresses both subsets and walks every outline (both families).
      it("keeps every glyph's outline and advance unchanged", { timeout: 120_000 }, () => {
        const changed: string[] = [];
        for (const [part, font] of [["primary", primary], ["secondary", secondary]] as const) {
          for (const cp of cmapOf(font)) {
            const got = font.glyphForCodePoint(cp);
            const want = original.glyphForCodePoint(cp);
            if (got.advanceWidth !== want.advanceWidth || JSON.stringify(got.path.commands) !== JSON.stringify(want.path.commands)) {
              changed.push(`${part} U+${cp.toString(16).toUpperCase()}`);
            }
          }
        }
        expect(changed).toEqual([]);
        expect([primary, secondary].map(f => [f.unitsPerEm, f.ascent, f.descent, f.lineGap]))
          .toEqual([0, 1].map(() => [original.unitsPerEm, original.ascent, original.descent, original.lineGap]));
      });

      it("declares disjoint unicode-ranges that match each file's cmap within the original font", () => {
        expect([...primaryFace.range].filter(cp => secondaryFace.range.has(cp))).toEqual([]);
        for (const [face, font] of [[primaryFace, primary], [secondaryFace, secondary]] as const) {
          const covered = [...originalSet].filter(cp => face.range.has(cp)).sort((x, y) => x - y);
          expect(covered).toEqual(cmapOf(font).sort((x, y) => x - y));
        }
      });

      it("keeps every app string, ASCII, Hangul jamo and the KS X 1001 syllables in the primary file", () => {
        const required = new Set([...sources, ...ksx1001Hangul()]);
        for (const r of config.primaryRanges) for (let cp = Number.parseInt(r.from, 16); cp <= Number.parseInt(r.to, 16); cp++) required.add(cp);
        for (const { text } of config.primaryText) for (const ch of text) required.add(ch.codePointAt(0)!);
        const primarySet = new Set(cmapOf(primary));
        const missing = [...required].filter(cp => originalSet.has(cp) && !primarySet.has(cp));
        expect(missing.map(cp => String.fromCodePoint(cp)), regenerate).toEqual([]);
        expect(ksx1001Hangul().size).toBe(2350);
      });

      it("never sends an app character the font lacks (e.g. emote emoji) to the secondary file", () => {
        const fetched = [...sources].filter(cp => !originalSet.has(cp) && secondaryFace.range.has(cp));
        expect(fetched.map(cp => String.fromCodePoint(cp))).toEqual([]);
      });

      it("fetches the secondary file for no missing symbol or emoji, only for Han ideographs the font lacks", () => {
        const han = (cp: number) => (cp >= 0x3400 && cp <= 0x4dbf) || (cp >= 0x4e00 && cp <= 0x9fff) || (cp >= 0xf900 && cp <= 0xfaff);
        const lacking = [...secondaryFace.range].filter(cp => !originalSet.has(cp) && !han(cp));
        expect(lacking.map(cp => `U+${cp.toString(16).toUpperCase()}`)).toEqual([]);
      });

      it("drops the reserved font name Galmuri from the subsets' names (OFL RFN, NOTICE.md)", () => {
        for (const font of [primary, secondary]) {
          expect([font.familyName, font.postscriptName, font.fullName]).toEqual([family.name, `${family.name}-Regular`, `${family.name} Regular`]);
          // fontkit's parsed name table (every record; not in @types/fontkit).
          const names = JSON.stringify((font as Font & { name: unknown }).name);
          expect(names).toContain(family.name);
          expect(names).not.toMatch(/galmuri|갈무리/iu);
        }
        expect(family.family).not.toMatch(/galmuri/iu);
      });
    });
  }

  it("keeps Phaser's metrics test string in the primary set (canvas texts measure it when made)", () => {
    const phaser = readFileSync(fileURLToPath(import.meta.resolve("phaser/src/gameobjects/text/TextStyle.js")), "utf8");
    const testString = /testString: \[ 'testString', '([^']+)' \]/u.exec(phaser)?.[1];
    expect(testString).toBeDefined();
    expect(config.primaryText.map(t => t.text)).toContain(testString);
  });

  it("ships the OFL text and the modification notice next to the fonts", () => {
    expect(readFileSync(`${fontsDir}/OFL.txt`, "utf8")).toContain("SIL Open Font License, Version 1.1");
    expect(readFileSync(`${fontsDir}/OFL.txt`, "utf8")).toContain("Copyright (c) 2019–2025 Lee Minseo");
    expect(readFileSync(`${fontsDir}/NOTICE.md`, "utf8")).toMatch(/Galmuri/u);
  });
});
