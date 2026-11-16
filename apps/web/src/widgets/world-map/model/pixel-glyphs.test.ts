import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it, vi } from "vitest";

import { BUBBLE_FONT, CANVAS_FONTS, createCanvasGlyphs, GLYPH_RETRY_MS, PHASER_METRICS_TEXT, PIXEL_TAG_FONT, type GlyphFonts } from "./pixel-glyphs";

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

describe("canvas glyphs (TD-003: canvas fonts are split by unicode-range)", () => {
  it("draws text whose glyphs are already loaded without loading or redrawing", async () => {
    const { fonts, settle } = fakeFonts("루나 ");
    const onLoaded = vi.fn(() => true);
    createCanvasGlyphs(fonts, PIXEL_TAG_FONT, onLoaded).request("루나");
    await settle();
    expect(fonts.check).toHaveBeenCalledWith(PIXEL_TAG_FONT, "루나");
    expect(fonts.load).not.toHaveBeenCalled();
    expect(onLoaded).not.toHaveBeenCalled();
  });

  it("loads the faces of a name with a glyph outside the primary file, then redraws once", async () => {
    const { fonts, settle } = fakeFonts("방각하 ");
    const onLoaded = vi.fn(() => true);
    const glyphs = createCanvasGlyphs(fonts, PIXEL_TAG_FONT, onLoaded);
    glyphs.request("똠방각하");
    expect(fonts.load).toHaveBeenCalledWith(PIXEL_TAG_FONT, "똠방각하");
    expect(onLoaded).not.toHaveBeenCalled();
    await settle();
    expect(onLoaded).toHaveBeenCalledTimes(1);
  });

  it("asks once per distinct text, so a per-frame setText costs a set lookup", async () => {
    const { fonts, settle } = fakeFonts("");
    const glyphs = createCanvasGlyphs(fonts, PIXEL_TAG_FONT, vi.fn(() => true));
    for (let frame = 0; frame < 60; frame++) glyphs.request("햏");
    await settle();
    expect(fonts.check).toHaveBeenCalledTimes(1);
    expect(fonts.load).toHaveBeenCalledTimes(1);
  });

  it("ignores empty text, a missing FontFaceSet and a failed load", async () => {
    const onLoaded = vi.fn(() => true);
    createCanvasGlyphs(undefined, PIXEL_TAG_FONT, onLoaded).request("뷁");
    const { fonts, fail } = fakeFonts("");
    const glyphs = createCanvasGlyphs(fonts, PIXEL_TAG_FONT, onLoaded);
    glyphs.request("");
    expect(fonts.check).not.toHaveBeenCalled();
    glyphs.request("뷁");
    await fail();
    expect(onLoaded).not.toHaveBeenCalled();
  });

  it("does not reload a failed text every frame, and asks once more after the retry delay", async () => {
    const { fonts, fail, settle } = fakeFonts("");
    const onLoaded = vi.fn(() => true);
    let now = 1_000;
    const glyphs = createCanvasGlyphs(fonts, PIXEL_TAG_FONT, onLoaded, { now: () => now });
    glyphs.request("뷁");
    await fail();
    for (let frame = 0; frame < 60; frame++) {
      now += 16;
      glyphs.request("뷁");
    }
    expect(fonts.check).toHaveBeenCalledTimes(1);
    expect(fonts.load).toHaveBeenCalledTimes(1);
    now = 1_000 + GLYPH_RETRY_MS - 1;
    glyphs.request("뷁");
    expect(fonts.load).toHaveBeenCalledTimes(1);
    now = 1_000 + GLYPH_RETRY_MS;
    glyphs.request("뷁");
    glyphs.request("뷁");
    expect(fonts.load).toHaveBeenCalledTimes(2);
    await settle();
    expect(onLoaded).toHaveBeenCalledTimes(1);
  });

  it("redraws on the next flush when the faces arrived while the scene could not draw", async () => {
    const { fonts, settle } = fakeFonts("");
    let active = false;
    const onLoaded = vi.fn(() => active);
    const glyphs = createCanvasGlyphs(fonts, PIXEL_TAG_FONT, onLoaded);
    glyphs.request("햏");
    await settle();
    expect(onLoaded).toHaveBeenCalledTimes(1);
    glyphs.flush();
    expect(onLoaded).toHaveBeenCalledTimes(2);
    active = true;
    glyphs.flush();
    glyphs.flush();
    expect(onLoaded).toHaveBeenCalledTimes(3);
  });

  it("does not redraw on flush when nothing was missed", () => {
    const onLoaded = vi.fn(() => true);
    createCanvasGlyphs(fakeFonts("").fonts, BUBBLE_FONT, onLoaded).flush();
    expect(onLoaded).not.toHaveBeenCalled();
  });

  it("names the quoted pixel family (a family ending in a number is not a CSS identifier)", () => {
    expect(PIXEL_TAG_FONT).toBe('10px "Loft Pixel 9"');
  });

  it("preloads every canvas font with Phaser's metrics string (metrics are cached when a text is made)", () => {
    const style = readFileSync(fileURLToPath(import.meta.resolve("phaser/src/gameobjects/text/TextStyle.js")), "utf8");
    expect(style).toContain(`testString: [ 'testString', '${PHASER_METRICS_TEXT}' ]`);
    expect(CANVAS_FONTS).toEqual([PIXEL_TAG_FONT, BUBBLE_FONT]);
    expect(BUBBLE_FONT).toBe('12px "Pretendard Variable"');
  });
});
