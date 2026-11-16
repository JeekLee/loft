/**
 * The locale and options of `formatStudioTime`. Exported so live e2e can format the same way in the page's own ICU
 * (Node's ICU writes ko-KR "AM" where Chromium writes "오전").
 */
export const studioTimeFormat = { locale: "ko-KR", options: { dateStyle: "medium", timeStyle: "short" } } as const satisfies { locale: string; options: Intl.DateTimeFormatOptions };
const dateTime = new Intl.DateTimeFormat(studioTimeFormat.locale, studioTimeFormat.options);

/** A server timestamp (ISO-8601) for display, e.g. "2026. 11. 5. 오후 3:00". */
export function formatStudioTime(iso: string): string {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? iso : dateTime.format(date);
}
