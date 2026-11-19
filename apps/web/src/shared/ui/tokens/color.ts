/**
 * Color tokens — the only place raw color values live.
 * Visual direction A "Midnight Studio" (밤의 다락 작업실, user decision 2026-11-04):
 * deep violet-navy night, lamp-lit violet and pink, a little neon.
 */
export const color = {
  transparent: "transparent",
  current: "currentColor",
  /** Page background. */
  bg: "#15121d",
  surface: {
    DEFAULT: "#221d2e",
    raised: "#2f2840",
  },
  border: {
    DEFAULT: "#3a3250",
  },
  text: {
    DEFAULT: "#ece6f5",
    muted: "#a99fbb",
  },
  primary: {
    DEFAULT: "#b46cff",
    /** Text and icons on a primary fill. */
    on: "#15121d",
  },
  /** M12 art-palette plate fills; INK is `bg`. */
  doorPlate: { VIOLET: "#b46cff", MINT: "#5ee3a1", AMBER: "#ffb454", PINK: "#ff5c8a", SKY: "#6e96e6", ORANGE: "#ff8c3c", LEAF: "#6eba78", BONE: "#ece6dc" },
  /** PERFORM badge and emphasis. */
  accent: "#ff5c8a",
  warm: "#ffb454",
  /** M23 emissive studio door signs (mockup --neon), brighter than warm badges. */
  neon: "#ffb02e",
  /** Connected, speaking. */
  live: "#5ee3a1",
  danger: "#ff6b6b",
  /** M22 쪽지 (✉) icon in the inbox (mockup ②). */
  message: "#9fb7ff",
  /**
   * "Sign in with Google" light theme, fixed by Google's branding guidelines
   * (https://developers.google.com/identity/branding-guidelines). Use only for that button.
   */
  google: {
    fill: "#ffffff",
    stroke: "#747775",
    text: "#1f1f1f",
  },
} as const;
