const fallback = ["system-ui", "-apple-system", "Segoe UI", "Apple SD Gothic Neo", "Noto Sans KR", "sans-serif"];

/**
 * Font tokens (Tailwind `font-*`, `text-*`). Pretendard for body and UI; the pixel font
 * Galmuri only for identity elements (Galmuri11: wordmark and headings, Galmuri9: name tags).
 * Galmuri is drawn on a pixel grid: Galmuri11 is sharp at multiples of 12px, Galmuri9 at 10px.
 * Faces are declared in `src/app/fonts.css`.
 */
export const font = {
  family: {
    sans: ["Pretendard Variable", "Pretendard", ...fallback],
    pixel: ["Galmuri11", ...fallback],
    tag: ["Galmuri9", ...fallback],
    mono: ["ui-monospace", "SFMono-Regular", "Menlo", "monospace"],
  },
  size: {
    xs: ["12px", { lineHeight: "16px" }],
    sm: ["14px", { lineHeight: "20px" }],
    base: ["16px", { lineHeight: "24px" }],
    lg: ["18px", { lineHeight: "28px" }],
    /** Galmuri9 name tag, 2× its grid. */
    tag: ["20px", { lineHeight: "28px" }],
    xl: ["24px", { lineHeight: "32px" }],
    "2xl": ["32px", { lineHeight: "40px" }],
    "3xl": ["48px", { lineHeight: "56px" }],
    /** Hero wordmark, Galmuri11 at 6× its grid. */
    "4xl": ["72px", { lineHeight: "80px" }],
  },
} as const;
