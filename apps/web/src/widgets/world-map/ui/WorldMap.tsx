import { type Insets, zeroInsets } from "@/shared/lib/geometry";
import { useEffect, useRef, useState } from "react";

import { useVoice } from "@/entities/voice";
import { useWorld, useWorldState } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";
import { clientEnv } from "@/shared/config/client-env";
import { features } from "@/shared/config/features";
import { recordClientEvent } from "@/shared/lib/telemetry";

import type { MapStatus } from "../model/map-session";
import type { MapEngine, MapEngineOptions } from "./engine";

const DOOR_NOTICE_MS = 3000;

/** Phaser needs a real canvas; jsdom (unit tests) has none. */
const canRunEngine = () => typeof navigator !== "undefined" && !/jsdom/i.test(navigator.userAgent);

type E2EWindow = { __LOFT_E2E__?: Record<string, unknown> };

type EngineModule = { startMapEngine: (options: MapEngineOptions) => MapEngine };
/** The Phaser chunk, loaded on demand (not in the main bundle). */
const loadPhaserEngine = (): Promise<EngineModule> => import("./engine");

/** The map engine owns the unified in-world interaction prompt; React owns floor/status overlays. */
export function WorldMap({ loadEngine, safeInsets = zeroInsets }: { loadEngine?: () => Promise<EngineModule>; safeInsets?: Insets } = {}) {
  const insetsRef = useRef(safeInsets);
  insetsRef.current = safeInsets;
  const { t } = useTranslation();
  const world = useWorld();
  /** M3 V7: the engine draws speaking rings from this store by subscription (null with voice off). */
  const voiceStore = useVoice()?.store ?? null;
  const floor = useWorldState((s) => s.floor);
  const studio = useWorldState((s) => s.studio);
  /** Rule 11: M4 studios stay dark (M2 "준비 중" doors) unless the flag is on. Fixed for the page's life. */
  const [studios] = useState(() => features.studios);
  const container = useRef<HTMLDivElement>(null);
  const engine = useRef<MapEngine | null>(null);
  const [status, setStatus] = useState<MapStatus>({ kind: "loading" });
  /** Bumped by the retry button when the engine chunk itself failed to load. */
  const [attempt, setAttempt] = useState(0);
  const [doorNotice, setDoorNotice] = useState(0);
  /** The prompt text the engine starts with; later language changes go through `setOpenPrompt` (no restart). */
  const openPrompt = t("world.map.openPrompt");
  const seatPrompt = t("world.map.seatPrompt");
  const standPrompt = t("world.map.standPrompt");
  const openPromptRef = useRef(openPrompt);
  const seatPromptRef = useRef(seatPrompt);
  const standPromptRef = useRef(standPrompt);
  seatPromptRef.current = seatPrompt;
  standPromptRef.current = standPrompt;
  openPromptRef.current = openPrompt;

  useEffect(() => {
    const parent = container.current;
    if (!parent || (!loadEngine && !canRunEngine())) return;
    let cancelled = false;
    let started: MapEngine | null = null;
    setStatus({ kind: "loading" });
    (loadEngine ?? loadPhaserEngine)().then(
      ({ startMapEngine }) => {
        if (cancelled) return;
        started = startMapEngine({
          parent,
          safeInsets: insetsRef.current,
          world,
          onDoor: studios ? (target) => world.useDoor(target) : () => setDoorNotice((n) => n + 1),
          studios,
          onHint: () => {},
          onStatus: setStatus,
          openPrompt: openPromptRef.current,
          seatPrompt: seatPromptRef.current,
          standPrompt: standPromptRef.current,
          voice: voiceStore,
        });
        engine.current = started;
        // Read-only views for the dev server's e2e and frame measurements only (review W9 M4): not in builds.
        if (clientEnv.isDev) {
          const live = started;
          const w = window as E2EWindow;
          w.__LOFT_E2E__ = {
            ...w.__LOFT_E2E__,
            mapStats: () => live.stats(),
            mapView: () => live.inspect(),
            mapToClient: (x: number, y: number) => live.toClient({ x, y }),
          };
        }
      },
      (error: unknown) => {
        if (cancelled) return;
        recordClientEvent("world_map_engine_load_failed", { reason: String(error) });
        setStatus({ kind: "error" });
      },
    );
    return () => {
      cancelled = true;
      started?.destroy();
      engine.current = null;
      // Nothing may keep the destroyed game reachable (or call into it) after the map is gone.
      const w = window as E2EWindow;
      if (w.__LOFT_E2E__) {
        for (const hook of ["mapStats", "mapView", "mapToClient"]) delete w.__LOFT_E2E__[hook];
      }
    };
  }, [world, loadEngine, attempt, studios, voiceStore]);

  useEffect(() => {
    engine.current?.setOpenPrompt(openPrompt, seatPrompt, standPrompt);
  }, [openPrompt, seatPrompt, standPrompt]);

  useEffect(() => { engine.current?.setSafeInsets?.(safeInsets); }, [safeInsets]);

  const retry = () => {
    if (engine.current) engine.current.retry();
    else setAttempt((n) => n + 1);
  };

  useEffect(() => {
    if (doorNotice === 0) return;
    const timer = setTimeout(() => setDoorNotice(0), DOOR_NOTICE_MS);
    return () => clearTimeout(timer);
  }, [doorNotice]);

  return (
    <section
      aria-label={t("world.map.region")}
      data-world-map-slot
      className="relative h-full min-h-0 overflow-hidden bg-bg"
    >
      <div ref={container} data-world-map-canvas className="absolute inset-0 touch-none" />
      {!features.uiV2 && studios && studio ? (
        <p className="pointer-events-none absolute left-3 top-3 flex max-w-full items-baseline gap-2 pr-6 font-pixel text-sm text-text">
          <span className="truncate">{studio.name}</span>
          {studio.locked ? <span className="shrink-0 font-tag text-tag text-warm">{t("world.studio.locked")}</span> : null}
        </p>
      ) : !features.uiV2 && floor ? (
        <p className="pointer-events-none absolute left-3 top-3 font-pixel text-sm text-text">
          {t("world.floor", { number: floor.number })}
        </p>
      ) : null}
      {status.kind === "loading" ? (
        <p className="pointer-events-none absolute inset-0 flex items-center justify-center text-sm text-text-muted">
          {t("world.map.loading")}
        </p>
      ) : null}
      {status.kind === "error" ? (
        <div
          role="alert"
          className="absolute inset-0 flex flex-col items-center justify-center gap-3 p-6 text-center text-sm text-text"
        >
          <p>{t("world.map.loadFailed")}</p>
          <button
            type="button"
            onClick={retry}
            className="min-h-10 rounded-lg border border-border bg-surface-raised px-4 text-text hover:border-primary"
          >
            {t("world.map.retry")}
          </button>
        </div>
      ) : null}
      <p role="status" className="pointer-events-none absolute inset-x-0 top-16 flex justify-center">
        {doorNotice > 0 ? (
          <span className="rounded-lg bg-surface-raised px-3 py-2 text-sm text-text">{t("world.map.doorNotReady")}</span>
        ) : null}
      </p>
    </section>
  );
}
