/**
 * Layout tokens: the responsive shell (user decision, M2: responsive-ready, no fixed px shell widths).
 * Below `breakpoint.panel` the right panel becomes a toggleable drawer and the map takes the full width.
 */
export const layout = {
  shell: { minMapHeight: "160px", compactHeight: "480px", collapsedWidth: "18rem", narrowSummaryTop: "176px" },
  phone: { top: "32px", bottom: "24px", gutter: "12px", landscapeGutter: "32px", landscapeTop: "16px", landscapeBottom: "20px", peek: "88px", half: "504px", sheetBottom: "112px", fullTop: "112px", drawer: "344px", quickButton: "56px", target: "48px" },
  inventory: { slot: "88px", detail: "280px", cover: "200px" },
  window: { width: "1220px", height: "820px", navWidth: "176px" },
  breakpoint: {
    /** Wide enough for the map plus the side panel. */
    panel: "900px",
    phoneWidth: 767,
    phoneHeight: 500,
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

/** R15 includes short, wide phone viewports. */
export const phoneLayoutQuery = `(max-width: ${layout.breakpoint.phoneWidth}px), (max-height: ${layout.breakpoint.phoneHeight}px)`;
