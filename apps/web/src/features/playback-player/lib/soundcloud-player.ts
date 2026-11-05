import type { PlayerEvent, VideoPlayer } from "@/entities/playback";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { loadSoundCloudApi, soundCloudSnippet, soundCloudWidgetUrl, type SCNamespace, type SCWidget } from "./soundcloud-api";

export type SoundCloudPlayerOptions = { loadApi?: () => Promise<SCNamespace>; now?: () => number };
/** One visible classic widget. Session owns the timeline; this adapter measures async drift against its last seek. */
export function createSoundCloudPlayer(options: SoundCloudPlayerOptions = {}): VideoPlayer {
  const now = options.now ?? (() => Date.now());
  const listeners = new Set<(event: PlayerEvent) => void>();
  let container: HTMLElement | null = null;
  let iframe: HTMLIFrameElement | null = null;
  let widget: SCWidget | null = null;
  let events: SCNamespace["Widget"]["Events"] | null = null;
  let generation = 0;
  let pending: { src: string; start: number } | null = null;
  let anchor = { position: 0, at: 0 };
  let ready = false, wanted = false, silent = false;
  let volume = 1, quietUntil = 0, ownSeekUntil = 0;
  let position: { ms: number; at: number } | null = null;
  let timer: ReturnType<typeof setInterval> | null = null;
  let blocked: ReturnType<typeof setTimeout> | null = null;
  let readiness: ReturnType<typeof setTimeout> | null = null;
  const emit = (event: PlayerEvent) => listeners.forEach((cb) => cb(event));
  const clearBlocked = () => { if (blocked) clearTimeout(blocked); blocked = null; };
  const expected = () => Math.max(0, anchor.position + (wanted ? now() - anchor.at : 0));
  const seek = (ms: number) => {
    anchor = { position: ms, at: now() }; position = null;
    quietUntil = ownSeekUntil = now() + 3000;
    if (ready && !silent) widget?.seekTo(ms);
  };
  const fail = (event: "snippet" | "unplayable") => {
    if (silent) return;
    silent = true; wanted = false; clearBlocked();
    if (readiness) clearTimeout(readiness);
    widget?.pause();
    recordClientEvent("playback_soundcloud_unplayable", { reason: event });
    emit(event);
  };
  const play = () => {
    if (silent) return;
    if (!wanted) anchor = { position: anchor.position, at: now() };
    wanted = true;
    if (!ready || !widget) return;
    clearBlocked();
    blocked = setTimeout(() => { blocked = null; emit("blocked"); }, 1500);
    widget.play();
  };
  const destroy = () => {
    generation++; ready = false;
    clearBlocked();
    if (timer) clearInterval(timer); timer = null;
    if (readiness) clearTimeout(readiness); readiness = null;
    if (widget && events) for (const event of Object.values(events)) {
      // SC clears its local callbacks before posting REMOVE_LISTENER; a detached iframe has no contentWindow.
      try { widget.unbind(event); } catch { /* The frame may already have been removed by React. */ }
    }
    if (iframe?.contentWindow) widget?.pause();
    widget = null; events = null;
    iframe?.remove(); iframe = null;
  };
  const create = () => {
    if (!container || !pending) return;
    const mine = generation;
    const frame = document.createElement("iframe");
    frame.src = soundCloudWidgetUrl(pending.src);
    frame.title = "SoundCloud";
    frame.allow = "autoplay";
    frame.tabIndex = -1;
    frame.width = "100%"; frame.height = "166";
    frame.style.border = "0";
    iframe = frame; container.append(frame);
    readiness = setTimeout(() => fail("unplayable"), 15000);
    (options.loadApi ?? loadSoundCloudApi)().then((api) => {
      if (mine !== generation) return;
      const w = api.Widget(frame); widget = w; events = api.Widget.Events;
      w.bind(events.ERROR, () => { if (mine === generation) fail("unplayable"); });
      w.bind(events.READY, () => {
        if (mine !== generation || silent) return;
        w.getCurrentSound((sound) => {
          if (mine !== generation || silent) return;
          if (soundCloudSnippet(sound)) { fail("snippet"); return; }
          if (readiness) clearTimeout(readiness); readiness = null;
          ready = true; w.setVolume(Math.round(volume * 100));
          seek(expected()); if (wanted) play();
        });
      });
      w.bind(events.PLAY, () => {
        if (mine !== generation) return;
        if (silent || !wanted) { w.pause(); return; }
        clearBlocked(); emit("playing");
      });
      const interrupted = () => {
        if (mine !== generation || !wanted || silent || !ready || now() < ownSeekUntil) return;
        position = null; emit("interrupted");
      };
      w.bind(events.PAUSE, interrupted);
      w.bind(events.FINISH, interrupted);
      w.bind(events.SEEK, interrupted);
      timer = setInterval(() => {
        // Hidden/throttled timers never seek. The session resynchronizes immediately on return.
        if (!ready || !wanted || silent || document.visibilityState === "hidden" || now() < quietUntil) return;
        w.getPosition((ms) => {
          if (mine !== generation || !wanted || silent || document.visibilityState === "hidden" || now() < quietUntil) return;
          position = { ms, at: now() };
          const errorMs = ms - expected();
          if (Math.abs(errorMs) > 200) { seek(expected()); play(); recordClientEvent("playback_drift_corrected", { errorMs, source: "SOUNDCLOUD" }); }
        });
      }, 1000);
    }, () => { if (mine === generation) fail("unplayable"); });
  };
  return {
    mount(element) {
      if (element === container) return;
      destroy(); container = element; create();
    },
    load(src, startMs) {
      wanted = false; silent = false; destroy();
      pending = { src, start: startMs }; anchor = { position: startMs, at: now() }; position = null; create();
    },
    play,
    seek,
    resync(ms) {
      anchor = { position: ms, at: now() };
      const mine = generation;
      if (!ready || !widget || silent) return;
      widget.getPosition((actual) => {
        if (mine !== generation || !wanted || silent || document.visibilityState === "hidden") return;
        position = { ms: actual, at: now() };
        const errorMs = actual - expected();
        if (Math.abs(errorMs) > 200) { seek(expected()); recordClientEvent("playback_drift_corrected", { errorMs, source: "SOUNDCLOUD" }); }
      });
    },
    positionMs: () => wanted && !silent && position ? position.ms + now() - position.at : null,
    setVolume(value) { volume = Math.min(1, Math.max(0, value)); if (ready) widget?.setVolume(Math.round(volume * 100)); },
    stop() { wanted = false; pending = null; destroy(); position = null; },
    onEvent(cb) { listeners.add(cb); return () => listeners.delete(cb); },
    dispose() { wanted = false; pending = null; destroy(); container = null; listeners.clear(); },
  };
}
