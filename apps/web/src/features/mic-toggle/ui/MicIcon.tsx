/** A pixel-ish microphone (24×24 grid, stroke `currentColor`); `crossed` adds the slash (off / refused). */
export function MicIcon({ crossed = false, className = "size-5" }: { crossed?: boolean; className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="square" aria-hidden="true" className={className}>
      <rect x="9" y="3" width="6" height="11" rx="3" />
      <path d="M5 11v1a7 7 0 0 0 14 0v-1M12 19v3M8 22h8" />
      {crossed ? <path d="M4 4l16 16" /> : null}
    </svg>
  );
}
