const fallback = ["system-ui", "-apple-system", "Segoe UI", "Apple SD Gothic Neo", "Noto Sans KR", "sans-serif"];

/**
 * Font tokens (Tailwind `font-*`, `text-*`). Pretendard for body and UI; the pixel font
 * Loft Pixel (Galmuri, renamed subsets) only for the logo (Loft Pixel 11) and in-world canvas text (Loft Pixel 9).
 * DOM headings and name labels use sans with the existing size scale.
 * The pixel font is drawn on a pixel grid: Loft Pixel 11 is sharp at multiples of 12px, Loft Pixel 9 at 10px.
 * Faces are declared in `src/app/fonts/loft-pixel.css`. Quoted: a family name ending in a number is not a CSS
 * identifier, and Tailwind joins the list as is.
 */
export const font = {
  family: {
    sans: ["Pretendard Variable", "Pretendard", ...fallback],
    pixel: ['"Loft Pixel 11"', ...fallback],
    tag: ['"Loft Pixel 9"', ...fallback],
    mono: ["ui-monospace", "SFMono-Regular", "Menlo", "monospace"],
  },
  size: {
    xs: ["12px", { lineHeight: "16px" }],
    sm: ["14px", { lineHeight: "20px" }],
    base: ["16px", { lineHeight: "24px" }],
    lg: ["18px", { lineHeight: "28px" }],
    /** DOM display-name size, retained from the existing type scale. */
    tag: ["20px", { lineHeight: "28px" }],
    /** Large DOM display-name size, retained from the existing type scale. */
    "tag-lg": ["30px", { lineHeight: "36px" }],
    xl: ["24px", { lineHeight: "32px" }],
    "2xl": ["32px", { lineHeight: "40px" }],
    "3xl": ["48px", { lineHeight: "56px" }],
    /** Hero wordmark, Loft Pixel 11 at 6× its grid. */
    "4xl": ["72px", { lineHeight: "80px" }],
  },
} as const;
