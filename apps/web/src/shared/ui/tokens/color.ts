/**
 * Color tokens — the only place raw color values live.
 * Visual design is not settled yet (design spec, open questions); these are a
 * warm, dim "loft at night" starting palette.
 */
export const color = {
  transparent: "transparent",
  current: "currentColor",
  surface: {
    base: "#1b1720",
    raised: "#262030",
    sunken: "#141118",
  },
  text: {
    primary: "#f3ece2",
    muted: "#a89fb3",
  },
  accent: {
    DEFAULT: "#f2a65a",
    strong: "#e0803a",
  },
  border: {
    DEFAULT: "#3a3145",
  },
  status: {
    ok: "#7bc47f",
    warn: "#e8c25a",
    danger: "#e0625a",
  },
} as const;
