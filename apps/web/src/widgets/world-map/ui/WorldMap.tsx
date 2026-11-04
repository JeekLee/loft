import { useEffect, useRef, useState } from "react";

import { useWorld, useWorldState } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";

import type { Interaction } from "../model/interaction";
import type { MapEngine, MapEngineOptions } from "./engine";

const DOOR_NOTICE_MS = 3000;

const hintKeys = {
  seat: "world.map.hint.seat",
  stand: "world.map.hint.stand",
  elevator: "world.map.hint.elevator",
  door: "world.map.hint.door",
} as const satisfies Record<Interaction["kind"], string>;

/** Phaser needs a real canvas; jsdom (unit tests) has none. */
const canRunEngine = () => typeof navigator !== "undefined" && !/jsdom/i.test(navigator.userAgent);

type E2EWindow = { __LOFT_E2E__?: Record<string, unknown> };

type EngineModule = { startMapEngine: (options: MapEngineOptions) => MapEngine };
/** The Phaser chunk, loaded on demand (not in the main bundle). */
const loadPhaserEngine = (): Promise<EngineModule> => import("./engine");

/**
 * The world map (spec §8: left side, Phaser canvas). The engine is a lazily loaded chunk that reads the
 * world store directly (positions at 20 Hz never go through React); React only shows the floor number, the
 * interaction hint (also a button, so touch and mouse users can act without the E key) and the
 * "준비 중" notice for studio doors.
 */
export function WorldMap({ loadEngine }: { loadEngine?: () => Promise<EngineModule> } = {}) {
  const { t } = useTranslation();
  const world = useWorld();
  const floor = useWorldState((s) => s.floor);
  const container = useRef<HTMLDivElement>(null);
  const engine = useRef<MapEngine | null>(null);
  const [ready, setReady] = useState(false);
  const [hint, setHint] = useState<Interaction | null>(null);
  const [doorNotice, setDoorNotice] = useState(0);

  useEffect(() => {
    const parent = container.current;
    if (!parent || (!loadEngine && !canRunEngine())) return;
    let cancelled = false;
    let started: MapEngine | null = null;
    void (loadEngine ?? loadPhaserEngine)().then(({ startMapEngine }) => {
      if (cancelled) return;
      started = startMapEngine({
        parent,
        world,
        onDoor: () => setDoorNotice((n) => n + 1),
        onHint: setHint,
      });
      engine.current = started;
      setReady(true);
      const w = window as E2EWindow;
      w.__LOFT_E2E__ = { ...w.__LOFT_E2E__, mapStats: () => started?.stats() };
    });
    return () => {
      cancelled = true;
      started?.destroy();
      engine.current = null;
    };
  }, [world, loadEngine]);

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
      {floor ? (
        <p className="pointer-events-none absolute left-3 top-3 font-pixel text-sm text-text">
          {t("world.floor", { number: floor.number })}
        </p>
      ) : null}
      {!ready ? (
        <p className="pointer-events-none absolute inset-0 flex items-center justify-center text-sm text-text-muted">
          {t("world.map.loading")}
        </p>
      ) : null}
      {hint ? (
        <button
          type="button"
          onClick={() => engine.current?.interact()}
          className="absolute left-3 top-10 flex min-h-10 items-center gap-2 rounded-lg border border-border bg-surface-raised px-3 text-sm text-text hover:border-primary"
        >
          <kbd className="rounded border border-border px-1 font-pixel text-tag">{t("world.map.interactKey")}</kbd>
          {t(hintKeys[hint.kind])}
        </button>
      ) : null}
      <p role="status" className="pointer-events-none absolute inset-x-0 top-16 flex justify-center">
        {doorNotice > 0 ? (
          <span className="rounded-lg bg-surface-raised px-3 py-2 text-sm text-text">{t("world.map.doorNotReady")}</span>
        ) : null}
      </p>
    </section>
  );
}
