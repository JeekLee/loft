/**
 * Layout tokens: the responsive shell (user decision, M2: responsive-ready, no fixed px shell widths).
 * Below `breakpoint.panel` the right panel becomes a toggleable drawer and the map takes the full width.
 */
export const layout = {
  breakpoint: {
    /** Wide enough for the map plus the side panel. */
    panel: "900px",
  },
  gridTemplateColumns: {
    /** Map (fluid) | side panel (fluid between 16rem and 24rem). */
    world: "minmax(0, 1fr) minmax(16rem, 24rem)",
  },
  width: {
    /** The drawer below the breakpoint: most of a phone screen, never wider than the desktop panel. */
    drawer: "min(85vw, 24rem)",
  },
} as const;

/** The media query `useMediaQuery` uses for the wide (side panel) layout. */
export const wideLayoutQuery = `(min-width: ${layout.breakpoint.panel})`;
