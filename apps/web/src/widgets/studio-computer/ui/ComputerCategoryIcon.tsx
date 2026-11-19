/** Tiny original pixel glyphs; color inherits the navigation state. */
export function ComputerCategoryIcon({ category }: { category: "studio" | "music" | "people" | "announcements" | "inform" }) {
  const paths = {
    studio: "M2 2h12v9H9v2h3v1H4v-1h3v-2H2V2Zm2 2v5h8V4H4Z",
    music: "M6 2h8v9h-2V5H8v8H6v1H2v-1H1v-3h1V9h4V2Zm4 7h2v3h-2V9Z",
    people: "M3 2h4v4H3V2Zm6 1h3v3H9V3ZM2 8h6v6H1v-4h1V8Zm8 0h3v2h1v4h-4V8Z",
    inform: "M2 2h12v12H2V2Zm2 2v8h8V4H4Zm3 1h2v4H7V5Zm0 5h2v1H7v-1Z",
    announcements: "M2 2h12v12H2V2Zm2 2v8h8V4H4Zm3 1h2v4H7V5Zm0 5h2v1H7v-1Z",
  };
  return <svg aria-hidden="true" focusable="false" viewBox="0 0 16 16" width="16" height="16" fill="currentColor" shapeRendering="crispEdges"><path d={paths[category]} /></svg>;
}
