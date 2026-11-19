/**
 * Layout tokens: the responsive shell (user decision, M2: responsive-ready, no fixed px shell widths).
 * Below `breakpoint.panel` the right panel becomes a toggleable drawer and the map takes the full width.
 */
export const layout = {
  shell: { minMapHeight: "160px", compactHeight: "480px", collapsedWidth: "18rem", narrowSummaryTop: "176px" },
  phone: { top: "32px", bottom: "24px", gutter: "12px", landscapeGutter: "32px", landscapeTop: "16px", landscapeBottom: "20px", miniHeight: "88px", sheetBottom: "112px", quickButton: "56px", target: "48px" },
  notification: { width: "400px", maxHeight: "min(70dvh, 640px)" },
  inventory: { slot: "88px", detail: "280px", cover: "200px", linkDialog: "620px", pickerHeight: "240px" },
  window: { width: "1220px", height: "820px", navWidth: "176px" },
  gathering: { time: "150px", adminTime: "120px" },
  /** M22 쪽지함 (mockup ⑤ ④ ⑧): window, conversation list column, 새 쪽지 dialog, phone sheet height. */
  messages: { width: "860px", height: "600px", list: "300px", dialog: "520px", sheet: "90dvh", inviteMinHeight: "220px" },
  breakpoint: {
    /** Wide enough for the map plus the side panel. */
    panel: "900px",
    phoneWidth: 767,
    phoneHeight: 500,
  },
  width: {
    studioPlaylistList: "220px",
    /** The drawer below the breakpoint: most of a phone screen, never wider than the desktop panel. */
    drawer: "min(85vw, 24rem)",
  },
} as const;

/** The media query `useMediaQuery` uses for the wide (side panel) layout. */
export const wideLayoutQuery = `(min-width: ${layout.breakpoint.panel})`;

/** R15 includes short, wide phone viewports. */
export const phoneLayoutQuery = `(max-width: ${layout.breakpoint.phoneWidth}px), (max-height: ${layout.breakpoint.phoneHeight}px)`;
