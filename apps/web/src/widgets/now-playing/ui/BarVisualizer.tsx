import { useEffect, useRef, useState } from "react";

import { barLevels, createSilenceWatch } from "../model/visualizer";

const BAR_COUNT = 16;

/**
 * The bar visualizer under an mp3 without lyrics (plan default): the shared mp3 `AnalyserNode` drawn as bars, written
 * straight to the DOM every frame (no React render per frame). Without an analyser — or with one that only hears
 * silence while the song plays (cross-origin media without CORS) — the bars fall back to a decorative animation.
 */
export function BarVisualizer({ analyser, playing }: { analyser: AnalyserNode | null; playing: boolean }) {
  const [fallback, setFallback] = useState(analyser === null);
  /** The mode the DOM shows, read every frame: state is set only when it changes. */
  const fallbackRef = useRef(fallback);
  const bars = useRef<(HTMLSpanElement | null)[]>([]);
  const playingRef = useRef(playing);
  playingRef.current = playing;

  useEffect(() => {
    const decorate = (on: boolean) => {
      if (on === fallbackRef.current) return;
      fallbackRef.current = on;
      // The decorative bars animate from their classes: drop the last live heights (review M5).
      if (on) for (const bar of bars.current) if (bar) bar.style.transform = "";
      setFallback(on);
    };
    if (analyser === null || typeof requestAnimationFrame !== "function") {
      decorate(true);
      return;
    }
    const bins = new Uint8Array(analyser.frequencyBinCount);
    const watch = createSilenceWatch();
    let frame = 0;
    const draw = () => {
      analyser.getByteFrequencyData(bins);
      if (watch.frame(bins, playingRef.current)) {
        decorate(true);
      } else {
        decorate(false);
        barLevels(bins, BAR_COUNT).forEach((level, i) => {
          const bar = bars.current[i];
          if (bar) bar.style.transform = `scaleY(${Math.max(0.04, level)})`;
        });
      }
      frame = requestAnimationFrame(draw);
    };
    frame = requestAnimationFrame(draw);
    return () => cancelAnimationFrame(frame);
  }, [analyser]);

  return (
    <div
      data-testid="visualizer"
      data-mode={fallback ? "decorative" : "live"}
      aria-hidden="true"
      className="flex h-24 w-full items-end gap-0.5"
    >
      {Array.from({ length: BAR_COUNT }, (_, i) => (
        <span
          key={i}
          ref={(el) => {
            bars.current[i] = el;
          }}
          className={`h-full flex-1 origin-bottom rounded-sm bg-primary ${
            fallback ? `scale-y-50 opacity-60 ${playing ? "eq-bar" : ""}` : "opacity-90"
          }`}
        />
      ))}
    </div>
  );
}
