/**
 * The default art when a song has no cover (plan default "커버도 없으면 기본 LP 그림"): a record whose grooves catch
 * the studio's violet lamp light, turning while the song plays. Decorative only.
 */
export function LpArt({ spinning, className = "" }: { spinning: boolean; className?: string }) {
  return (
    <svg data-testid="lp-art" viewBox="0 0 100 100" aria-hidden="true" className={className}>
      <g className={spinning ? "lp-spin origin-center" : ""}>
        <circle cx="50" cy="50" r="48" className="fill-bg stroke-border" strokeWidth="1" />
        {[42, 37, 32, 27].map((r) => (
          <circle key={r} cx="50" cy="50" r={r} className="fill-none stroke-surface-raised" strokeWidth="1.5" />
        ))}
        <path d="M 22 30 A 36 36 0 0 1 44 15" className="fill-none stroke-primary" strokeWidth="2" strokeLinecap="round" opacity="0.6" />
        <circle cx="50" cy="50" r="16" className="fill-accent" />
        <circle cx="50" cy="50" r="10" className="fill-none stroke-bg" strokeWidth="0.75" opacity="0.5" />
        <circle cx="50" cy="50" r="2.5" className="fill-bg" />
      </g>
    </svg>
  );
}
