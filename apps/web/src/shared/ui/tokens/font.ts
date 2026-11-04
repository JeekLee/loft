/** Font tokens (Tailwind `font-*`, `text-*`). */
export const font = {
  family: {
    sans: [
      "Pretendard",
      "system-ui",
      "-apple-system",
      "Segoe UI",
      "Apple SD Gothic Neo",
      "Noto Sans KR",
      "sans-serif",
    ],
    mono: ["ui-monospace", "SFMono-Regular", "Menlo", "monospace"],
  },
  size: {
    xs: ["12px", { lineHeight: "16px" }],
    sm: ["14px", { lineHeight: "20px" }],
    base: ["16px", { lineHeight: "24px" }],
    lg: ["18px", { lineHeight: "28px" }],
    xl: ["24px", { lineHeight: "32px" }],
    "2xl": ["32px", { lineHeight: "40px" }],
    "3xl": ["48px", { lineHeight: "56px" }],
  },
} as const;
