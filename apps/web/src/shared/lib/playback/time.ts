/** A song time as `m:ss` (plan: the progress row `1:23 / 3:45`); negative or invalid → `0:00`. */
export function formatSongTime(ms: number): string {
  const total = Number.isFinite(ms) && ms > 0 ? Math.floor(ms / 1000) : 0;
  const minutes = Math.floor(total / 60);
  const seconds = total % 60;
  return `${minutes}:${String(seconds).padStart(2, "0")}`;
}
