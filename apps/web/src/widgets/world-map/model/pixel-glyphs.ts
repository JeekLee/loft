/** The canvas pixel family, quoted: a family name ending in a number is not a CSS identifier. */
export const PIXEL_TAG_FAMILY = '"Loft Pixel 9"';
/** `FontFaceSet.check`/`load` font for canvas text (unicode-range picks the face, the size does not). */
export const PIXEL_TAG_FONT = `10px ${PIXEL_TAG_FAMILY}`;

/**
 * Phaser measures a text's metrics with this string when the text is made (TextStyle `testString`), so its faces
 * must be in before any canvas text exists: the pixel font's primary file holds it (`subset.config.json`).
 */
export const PHASER_METRICS_TEXT = "|MÃ‰qgy";
/** Speech-bubble font (Pretendard, also served as unicode-range subsets by its package). */
export const BUBBLE_FONT = '12px "Pretendard Variable"';
/** Fonts the scene's texts are made with (pixel tags; Pretendard speech bubbles). */
export const CANVAS_FONTS = [PIXEL_TAG_FONT, BUBBLE_FONT] as const;

export type GlyphFonts = Pick<FontFaceSet, "check" | "load">;

/** Distinct texts remembered before the memo starts over (names, plates and intros on a floor stay far below). */
const MEMO_LIMIT = 512;
/** A FontFace whose load failed stays `error`, so a failed text is asked again only after this delay, not every frame. */
export const GLYPH_RETRY_MS = 30_000;

/**
 * Canvas text is drawn once and never redraws when a web font arrives later. Both canvas fonts are split by
 * unicode-range (the pixel font into a primary file, loaded before the scene draws, and a secondary file, TD-003;
 * Pretendard by its package), so a name or bubble with a rare syllable would stay in the fallback font.
 * `request(text)` loads the faces `text` needs when they are not in yet and calls `redraw` after they arrive.
 * `redraw` returns false when it cannot draw now (scene inactive); `flush()`, called while the scene runs, then
 * redraws once. A failed load keeps `text` until `GLYPH_RETRY_MS` has passed, then its next `request` tries again.
 */
export function createCanvasGlyphs(
  fonts: GlyphFonts | undefined,
  font: string,
  redraw: () => boolean,
  { now = Date.now }: { now?: () => number } = {},
) {
  /** Text → time from which it may be asked again (Infinity: loaded or loading). */
  const known = new Map<string, number>();
  let missed = false;
  return {
    request(text: string) {
      if (!fonts || text === "" || now() < (known.get(text) ?? -Infinity)) return;
      if (known.size >= MEMO_LIMIT) known.clear();
      known.set(text, Infinity);
      if (fonts.check(font, text)) return;
      fonts.load(font, text).then(
        () => { if (!redraw()) missed = true; },
        () => { known.set(text, now() + GLYPH_RETRY_MS); },
      );
    },
    flush() {
      if (missed && redraw()) missed = false;
    },
  };
}
