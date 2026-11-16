import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it, vi } from "vitest";

import { CANVAS_FONTS, createPixelGlyphs, PHASER_METRICS_TEXT, PIXEL_TAG_FONT, type GlyphFonts } from "./pixel-glyphs";

/** A FontFaceSet whose faces load when `settle()` runs; `loaded` holds the characters whose face is in. */
function fakeFonts(primary: string) {
  const loaded = new Set(primary);
  const pending: { text: string; resolve: () => void; reject: (error: Error) => void }[] = [];
  const fonts: GlyphFonts = {
    check: vi.fn((_font: string, text?: string) => [...(text ?? "")].every(ch => loaded.has(ch))),
    load: vi.fn((_font: string, text?: string) => new Promise<FontFace[]>((resolve, reject) => {
      pending.push({ text: text ?? "", resolve: () => { for (const ch of text ?? "") loaded.add(ch); resolve([]); }, reject });
    })),
  };
  const settle = async () => { for (const p of pending.splice(0)) p.resolve(); await Promise.resolve(); await Promise.resolve(); };
  const fail = async () => { for (const p of pending.splice(0)) p.reject(new Error("network")); await Promise.resolve(); await Promise.resolve(); };
  return { fonts, settle, fail };
}

describe("pixel glyphs for canvas text (TD-003: the pixel font is split by unicode-range)", () => {
  it("draws text whose glyphs are already loaded without loading or redrawing", async () => {
    const { fonts, settle } = fakeFonts("루나 ");
    const onLoaded = vi.fn();
    createPixelGlyphs(fonts, PIXEL_TAG_FONT, onLoaded).request("루나");
    await settle();
    expect(fonts.check).toHaveBeenCalledWith(PIXEL_TAG_FONT, "루나");
    expect(fonts.load).not.toHaveBeenCalled();
    expect(onLoaded).not.toHaveBeenCalled();
  });

  it("loads the faces of a name with a glyph outside the primary file, then redraws once", async () => {
    const { fonts, settle } = fakeFonts("방각하 ");
    const onLoaded = vi.fn();
    const glyphs = createPixelGlyphs(fonts, PIXEL_TAG_FONT, onLoaded);
    glyphs.request("똠방각하");
    expect(fonts.load).toHaveBeenCalledWith(PIXEL_TAG_FONT, "똠방각하");
    expect(onLoaded).not.toHaveBeenCalled();
    await settle();
    expect(onLoaded).toHaveBeenCalledTimes(1);
  });

  it("asks once per distinct text, so a per-frame setText costs a set lookup", async () => {
    const { fonts, settle } = fakeFonts("");
    const glyphs = createPixelGlyphs(fonts, PIXEL_TAG_FONT, vi.fn());
    for (let frame = 0; frame < 60; frame++) glyphs.request("햏");
    await settle();
    expect(fonts.check).toHaveBeenCalledTimes(1);
    expect(fonts.load).toHaveBeenCalledTimes(1);
  });

  it("ignores empty text, a missing FontFaceSet and a failed load", async () => {
    const onLoaded = vi.fn();
    createPixelGlyphs(undefined, PIXEL_TAG_FONT, onLoaded).request("뷁");
    const { fonts, fail } = fakeFonts("");
    const glyphs = createPixelGlyphs(fonts, PIXEL_TAG_FONT, onLoaded);
    glyphs.request("");
    expect(fonts.check).not.toHaveBeenCalled();
    glyphs.request("뷁");
    await fail();
    expect(onLoaded).not.toHaveBeenCalled();
  });

  it("names the quoted pixel family (a family ending in a number is not a CSS identifier)", () => {
    expect(PIXEL_TAG_FONT).toBe('10px "Loft Pixel 9"');
  });

  it("preloads every canvas font with Phaser's metrics string (metrics are cached when a text is made)", () => {
    const style = readFileSync(fileURLToPath(import.meta.resolve("phaser/src/gameobjects/text/TextStyle.js")), "utf8");
    expect(style).toContain(`testString: [ 'testString', '${PHASER_METRICS_TEXT}' ]`);
    expect(CANVAS_FONTS).toEqual([PIXEL_TAG_FONT, '12px "Pretendard Variable"']);
  });
});
