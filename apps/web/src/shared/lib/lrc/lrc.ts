/** One timed lyric line. `text` may be empty (an instrumental pause). */
export type LrcLine = { timeMs: number; text: string };

const TIME_TAG = /\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]/gu;
const OFFSET_TAG = /^\s*\[offset:\s*([+-]?\d+)\s*\]\s*$/iu;

const fractionMs = (digits: string | undefined) => (digits === undefined ? 0 : Math.round(Number(`0.${digits}`) * 1000));

/**
 * Parses LRC lyrics (plan P8: the current line is highlighted). Lines are `[mm:ss.xx]text`; a line may carry several
 * time tags (repeated chorus). Metadata tags (`[ar:…]`) and untimed lines are dropped; `[offset:ms]` shifts every line
 * (positive = earlier, as in the LRC convention). Sorted by time, stable for equal times.
 */
export function parseLrc(text: string): LrcLine[] {
  let offsetMs = 0;
  const lines: LrcLine[] = [];
  for (const raw of text.split(/\r?\n/u)) {
    const offset = OFFSET_TAG.exec(raw);
    if (offset) {
      offsetMs = Number(offset[1]);
      continue;
    }
    const times: number[] = [];
    TIME_TAG.lastIndex = 0;
    let match: RegExpExecArray | null;
    let end = 0;
    while ((match = TIME_TAG.exec(raw)) !== null && match.index === end) {
      times.push(Number(match[1]) * 60_000 + Number(match[2]) * 1000 + fractionMs(match[3]));
      end = TIME_TAG.lastIndex;
    }
    if (times.length === 0) continue;
    const rest = raw.slice(end).trim();
    for (const timeMs of times) lines.push({ timeMs, text: rest });
  }
  return lines
    .map((line) => ({ timeMs: Math.max(0, line.timeMs - offsetMs), text: line.text }))
    .sort((a, b) => a.timeMs - b.timeMs);
}

/** The index of the line being sung at `positionMs` (the last line whose time has come), `-1` before the first. */
export function currentLineIndex(lines: readonly LrcLine[], positionMs: number): number {
  let low = 0;
  let high = lines.length - 1;
  let found = -1;
  while (low <= high) {
    const mid = (low + high) >> 1;
    if (lines[mid]!.timeMs <= positionMs) {
      found = mid;
      low = mid + 1;
    } else {
      high = mid - 1;
    }
  }
  return found;
}
