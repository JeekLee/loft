const dateTime = new Intl.DateTimeFormat("ko-KR", { dateStyle: "medium", timeStyle: "short" });

/** A server timestamp (ISO-8601) for display, e.g. "2026. 11. 5. 오후 3:00". */
export function formatStudioTime(iso: string): string {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? iso : dateTime.format(date);
}
