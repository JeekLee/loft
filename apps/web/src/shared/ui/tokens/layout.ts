/**
 * Layout tokens: the responsive shell (user decision, M2: responsive-ready, no fixed px shell widths).
 * Below `breakpoint.panel` the right panel becomes a toggleable drawer and the map takes the full width.
 */
export const layout = {
  shell: { minMapHeight: "160px", compactHeight: "480px", collapsedWidth: "18rem", narrowSummaryTop: "176px" },
  inventory: { slot: "88px", detail: "280px", cover: "200px" },
  window: { width: "1220px", height: "820px", navWidth: "176px" },
  breakpoint: {
    /** Wide enough for the map plus the side panel. */
    panel: "900px",
  },
  width: {
    /** The drawer below the breakpoint: most of a phone screen, never wider than the desktop panel. */
    drawer: "min(85vw, 24rem)",
  },
  minHeight: {
    /** M5: the now-playing YouTube player (YouTube's minimum visible player is 200×200; plan "16:9, 최소 200px"). */
    video: "200px",
  },
} as const;

/** The media query `useMediaQuery` uses for the wide (side panel) layout. */
export const wideLayoutQuery = `(min-width: ${layout.breakpoint.panel})`;
