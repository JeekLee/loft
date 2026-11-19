import { type Insets, zeroInsets } from "@/shared/lib/geometry";
import { useEffect, useRef, useState } from "react";

import { setBoardUnread } from "@/entities/bulletin";
import { useVoice } from "@/entities/voice";
import { useWorld } from "@/entities/world";
import { openBoard, openComputer, openEasel } from "@/features/game-shell";
import { useTranslation } from "@/shared/lib/i18n";
import { clientEnv } from "@/shared/config/client-env";
import { recordClientEvent } from "@/shared/lib/telemetry";

import type { MapStatus } from "../model/map-session";
import type { MapEngine, MapEngineOptions } from "./engine";

/** Phaser needs a real canvas; jsdom (unit tests) has none. */
const canRunEngine = () => typeof navigator !== "undefined" && !/jsdom/i.test(navigator.userAgent);

type E2EWindow = { __LOFT_E2E__?: Record<string, unknown> };

type EngineModule = { startMapEngine: (options: MapEngineOptions) => MapEngine };
/** The Phaser chunk, loaded on demand (not in the main bundle). */
const loadPhaserEngine = (): Promise<EngineModule> => import("./engine");

/** The map engine owns the unified in-world interaction prompt; React owns floor/status overlays. */
export function WorldMap({ onPersonClicked, loadEngine, safeInsets = zeroInsets, onReportDoorPhoto }: { onPersonClicked?: (userId: string, anchor: { x: number; y: number }) => void; onReportDoorPhoto?: (studioId: string, photoVersion: number) => void; loadEngine?: () => Promise<EngineModule>; safeInsets?: Insets } = {}) {
  const personRef = useRef(onPersonClicked);
  personRef.current = onPersonClicked;
  const reportRef = useRef(onReportDoorPhoto);
  reportRef.current = onReportDoorPhoto;
  const insetsRef = useRef(safeInsets);
  insetsRef.current = safeInsets;
  const { t } = useTranslation();
  const world = useWorld();
  /** M3 V7: the engine draws speaking rings from this store by subscription (null with voice off). */
  const voiceStore = useVoice()?.store ?? null;
  const container = useRef<HTMLDivElement>(null);
  const engine = useRef<MapEngine | null>(null);
  const [status, setStatus] = useState<MapStatus>({ kind: "loading" });
  const statusRef = useRef(status);
  statusRef.current = status;
  /** Bumped by the retry button when the engine chunk itself failed to load. */
  const [attempt, setAttempt] = useState(0);
  /** The prompt text the engine starts with; later language changes go through `setOpenPrompt` (no restart). */
  const openPrompt = t("world.map.openPrompt");
  const seatPrompt = t("world.map.seatPrompt");
  const standPrompt = t("world.map.standPrompt");
  const boardPrompt = t("world.map.boardPrompt");
  const computerPrompt = t("world.map.computerPrompt");
  const windowPrompts = useRef({ boardPrompt, computerPrompt });
  windowPrompts.current = { boardPrompt, computerPrompt };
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
          onDoor: (target) => world.useDoor(target),
          onPersonClicked: (userId, anchor) => personRef.current?.(userId, anchor),
          onReportDoorPhoto: (studioId, version) => {
            // K5 owns opening the report form.
            reportRef.current?.(studioId, version);
          },
          onEasel: (slot) => { const studio = world.store.getState().slots[slot]; if (studio?.studioId) openEasel(studio.studioId, slot); },
          onWindow: (kind) => kind === "board" ? openBoard() : openComputer(),
          boardPrompt: windowPrompts.current.boardPrompt,
          computerPrompt: windowPrompts.current.computerPrompt,
          onHint: () => {},
          onStatus: setStatus,
          openPrompt: openPromptRef.current,
          seatPrompt: seatPromptRef.current,
          standPrompt: standPromptRef.current,
          voice: voiceStore,
        });
        engine.current = started;
        // Dev-only inspection and unread test toggle for hermetic e2e; not installed in builds.
        if (clientEnv.isDev) {
          const live = started;
          const w = window as E2EWindow;
          w.__LOFT_E2E__ = {
            ...w.__LOFT_E2E__,
            setBoardUnread,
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
        for (const hook of ["mapStats", "mapView", "mapToClient", "setBoardUnread"]) delete w.__LOFT_E2E__[hook];
      }
    };
  }, [world, loadEngine, attempt, voiceStore]);

  // Dev-only readiness hooks for hermetic e2e (M21 T6): installed with the map slot, before the engine chunk
  // loads, so a helper can fail fast on "error" (map/engine load failure) instead of waiting out its budget.
  useEffect(() => {
    if (!clientEnv.isDev) return;
    const w = window as E2EWindow;
    w.__LOFT_E2E__ = {
      ...w.__LOFT_E2E__,
      mapStatus: () => statusRef.current.kind,
      worldState: () => {
        const { status: worldStatus, selfUserId, seq, floor } = world.store.getState();
        return { status: worldStatus, selfUserId, seq: Number(seq), mapId: floor?.mapId ?? null };
      },
    };
    return () => {
      if (w.__LOFT_E2E__) for (const hook of ["mapStatus", "worldState"]) delete w.__LOFT_E2E__[hook];
    };
  }, [world]);

  useEffect(() => {
    engine.current?.setOpenPrompt(openPrompt, seatPrompt, standPrompt);
    engine.current?.setWindowPrompts(boardPrompt, computerPrompt);
  }, [openPrompt, seatPrompt, standPrompt, boardPrompt, computerPrompt]);

  useEffect(() => { engine.current?.setSafeInsets?.(safeInsets); }, [safeInsets]);

  const retry = () => {
    if (engine.current) engine.current.retry();
    else setAttempt((n) => n + 1);
  };

  return (
    <section
      aria-label={t("world.map.region")}
      data-world-map-slot
      className="relative h-full min-h-0 overflow-hidden bg-bg"
    >
      <div ref={container} data-world-map-canvas className="absolute inset-0 touch-none" />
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
    </section>
  );
}
