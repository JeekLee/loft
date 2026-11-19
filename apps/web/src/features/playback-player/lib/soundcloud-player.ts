import type { PlayerEvent, VideoPlayer } from "@/entities/playback";
import { hideSoundCloudFrame, soundCloudSnippet, type SCSound } from "@/shared/lib/soundcloud";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { loadSoundCloudApi, soundCloudWidgetUrl, SOUNDCLOUD_WIDGET_OPTIONS, type SCNamespace, type SCWidget } from "./soundcloud-api";

export type SoundCloudPlayerOptions = { loadApi?: () => Promise<SCNamespace>; now?: () => number };
/** One hidden widget audio engine. Session owns the timeline; this adapter measures async drift against its last seek. */
export function createSoundCloudPlayer(options: SoundCloudPlayerOptions = {}): VideoPlayer {
  const now = options.now ?? (() => Date.now());
  const listeners = new Set<(event: PlayerEvent, positionMs?: number) => void>();
  const beforePlayListeners = new Set<() => void>();
  const metadataListeners = new Set<(sound: SCSound) => void>();
  let container: HTMLElement | null = null;
  let iframe: HTMLIFrameElement | null = null;
  let widget: SCWidget | null = null;
  let namespace: SCNamespace | null = null;
  let events: SCNamespace["Widget"]["Events"] | null = null;
  let generation = 0;
  let pending: { src: string; start: number } | null = null;
  let anchor = { position: 0, at: 0 };
  let ready = false, wanted = false, silent = false;
  let retained = false;
  let volume = 1, quietUntil = 0;
  // Echo expectations expire independently of the three-second drift quiet period.
  let seekEcho: { target: number; until: number; seek: boolean; progress: boolean; pause: boolean } | null = null;
  let playEchoUntil: number | null = null;
  let position: { ms: number; at: number } | null = null;
  let timer: ReturnType<typeof setInterval> | null = null;
  // Both budgets count visible time only, including across timer freezes.
  const budget = (duration: number, expired: () => void) => {
    let remaining = duration, since = 0;
    let timer: ReturnType<typeof setTimeout> | null = null;
    let running = false;
    const pause = () => {
      if (timer !== null) { clearTimeout(timer); timer = null; remaining = Math.max(0, remaining - (now() - since)); }
    };
    const resume = () => {
      if (!running || timer !== null || document.visibilityState === "hidden") return;
      since = now(); timer = setTimeout(() => { timer = null; running = false; expired(); }, remaining);
    };
    return { start() { pause(); remaining = duration; running = true; resume(); },
      clear() { pause(); running = false; }, visibility() { if (document.visibilityState === "hidden") pause(); else resume(); } };
  };
  const emit = (event: PlayerEvent, positionMs?: number) => listeners.forEach((cb) => positionMs === undefined ? cb(event) : cb(event, positionMs));
  const blocked = budget(1500, () => emit("blocked"));
  const readiness = budget(15000, () => fail("transient"));
  const onVisibility = () => { blocked.visibility(); readiness.visibility(); };
  let observingVisibility = false;
  const clearBlocked = () => blocked.clear();
  const expected = () => Math.max(0, anchor.position + (wanted ? now() - anchor.at : 0));
  const seek = (ms: number) => {
    anchor = { position: ms, at: now() }; position = null;
    quietUntil = now() + 3000;
    emit("seeked", ms);
    if (ready && !silent && widget) {
      seekEcho = { target: ms, until: now() + 500, seek: true, progress: true, pause: true };
      widget.seekTo(ms);
    }
  };
  const fail = (event: "snippet" | "unplayable" | "transient") => {
    if (silent) return;
    clearBlocked(); readiness.clear();
    if (event !== "transient") { silent = true; wanted = false; widget?.pause(); }
    recordClientEvent("playback_soundcloud_unplayable", { reason: event });
    emit(event);
  };
  const play = () => {
    if (silent || retained) return;
    if (!wanted) anchor = { position: anchor.position, at: now() };
    wanted = true;
    if (!ready || !widget) return;
    clearBlocked();
    blocked.start();
    playEchoUntil = now() + 500;
    beforePlayListeners.forEach(listener => listener());
    widget.play();
  };
  const reset = () => {
    generation++; ready = false; seekEcho = null; playEchoUntil = null;
    clearBlocked();
    if (timer) clearInterval(timer); timer = null;
    readiness.clear();
    if (widget && events) for (const event of Object.values(events)) {
      // SC clears its local callbacks before posting REMOVE_LISTENER; a detached iframe has no contentWindow.
      try { widget.unbind(event); } catch { /* The frame may already have been removed by React. */ }
    }
    if (iframe?.contentWindow) widget?.pause();
  };
  const destroy = () => {
    if (observingVisibility) document.removeEventListener("visibilitychange", onVisibility); observingVisibility = false;
    reset(); widget = null; events = null; namespace = null;
    iframe?.remove(); iframe = null;
  };
  const bind = (api: SCNamespace, frame: HTMLIFrameElement, mine: number, reload: boolean) => {
    if (mine !== generation) return;
    namespace = api;
    const w = widget ?? api.Widget(frame); widget = w; events = api.Widget.Events;
    w.bind(events.ERROR, () => { if (mine === generation) fail("unplayable"); });
    const onReady = () => {
      if (mine !== generation || silent) return;
      w.getCurrentSound((sound) => {
        if (mine !== generation || silent) return;
        if (soundCloudSnippet(sound)) { fail("snippet"); return; }
        metadataListeners.forEach(cb => cb(sound));
        readiness.clear();
        ready = true; w.setVolume(Math.round(volume * 100));
        seek(expected()); if (wanted) play();
      });
    };
    if (!reload) w.bind(events.READY, onReady);
    w.bind(events.PLAY, () => {
      if (mine !== generation || !ready) return;
      if (silent || !wanted) { w.pause(); return; }
      const own = playEchoUntil !== null && now() <= playEchoUntil;
      playEchoUntil = null;
      if (own && seekEcho) seekEcho.pause = false;
      clearBlocked(); emit("playing", expected());
    });
    const interrupted = () => {
      if (mine !== generation || !wanted || retained || silent || !ready) return;
      position = null; emit("interrupted");
    };
    const consumeSeekEcho = (kind: "seek" | "progress", data?: { currentPosition: number }) => {
      if (!seekEcho || now() > seekEcho.until || !seekEcho[kind]
        || typeof data?.currentPosition !== "number" || Math.abs(data.currentPosition - seekEcho.target) > 200) return false;
      seekEcho[kind] = false;
      // The widget may reply with progress before SEEK (even in the same millisecond).
      // Each reply acknowledges independently; neither consumes the other reply.
      return true;
    };
    w.bind(events.PAUSE, () => {
      if (mine !== generation) return;
      if (seekEcho?.pause && now() <= seekEcho.until) { seekEcho.pause = false; return; }
      interrupted();
    });
    w.bind(events.FINISH, () => {
      if (mine !== generation || !wanted || silent || !ready) return;
      emit("ended");
      interrupted();
    });
    w.bind(events.SEEK, data => { if (mine === generation && !consumeSeekEcho("seek", data)) interrupted(); });
    w.bind(events.PLAY_PROGRESS, data => { if (mine === generation) consumeSeekEcho("progress", data); });
    timer = setInterval(() => {
      // Hidden/throttled timers never seek. The session resynchronizes immediately on return.
      if (!ready || !wanted || retained || silent || document.visibilityState === "hidden" || now() < quietUntil) return;
      w.getPosition((ms) => {
        if (mine !== generation || !wanted || retained || silent || document.visibilityState === "hidden" || now() < quietUntil) return;
        position = { ms, at: now() };
        const errorMs = ms - expected();
        if (Math.abs(errorMs) > 200) { seek(expected()); play(); recordClientEvent("playback_drift_corrected", { errorMs, source: "SOUNDCLOUD" }); }
      });
    }, 1000);
    if (reload && pending) {
      const url = /^\d+$/u.test(pending.src) ? `https://api.soundcloud.com/tracks/${pending.src}` : pending.src;
      w.load(url, { ...SOUNDCLOUD_WIDGET_OPTIONS, callback: onReady });
    }
  };
  const create = () => {
    if (!container || !pending) return;
    if (!observingVisibility) { document.addEventListener("visibilitychange", onVisibility); observingVisibility = true; }
    const mine = generation;
    const frame = iframe ?? document.createElement("iframe");
    if (!iframe) {
      frame.title = "SoundCloud"; frame.allow = "autoplay"; frame.tabIndex = -1;
      hideSoundCloudFrame(frame);
      iframe = frame; container.append(frame);
    }
    if (widget && namespace) { readiness.start(); bind(namespace, frame, mine, true); }
    else {
      (options.loadApi ?? loadSoundCloudApi)().then(api => {
        if (mine !== generation || !pending) return;
        // Start navigation only after the SDK can observe READY (including its late-binding cache).
        readiness.start();
        frame.src = soundCloudWidgetUrl(pending.src);
        bind(api, frame, mine, false);
      },
        () => { if (mine === generation) fail("transient"); });
    }
  };

  return {
    mount(element) {
      if (element === container) return;
      destroy(); container = element; create();
    },
    load(src, startMs) {
      retained = false; wanted = false; silent = false; reset();
      pending = { src, start: startMs }; anchor = { position: startMs, at: now() }; position = null; create();
    },
    play,
    pause() { wanted = false; clearBlocked(); if (ready) widget?.pause(); },
    seek,
    resync(ms) {
      anchor = { position: ms, at: now() };
      const mine = generation;
      if (!ready || !widget || silent) return;
      widget.getPosition((actual) => {
        if (mine !== generation || !wanted || retained || silent || document.visibilityState === "hidden") return;
        position = { ms: actual, at: now() };
        const errorMs = actual - expected();
        // Only resume when correction actually seeks; redundant widget play can emit PAUSE.
        if (Math.abs(errorMs) > 200) { seek(expected()); play(); recordClientEvent("playback_drift_corrected", { errorMs, source: "SOUNDCLOUD" }); }
      });
    },
    positionMs: () => wanted && !silent && position ? position.ms + now() - position.at : null,
    setVolume(value) { volume = Math.min(1, Math.max(0, value)); if (ready) widget?.setVolume(Math.round(volume * 100)); },
    stop() { wanted = false; pending = null; reset(); position = null; },
    relinquishOwnership() { retained = true; clearBlocked(); },
    onBeforePlay(cb) { beforePlayListeners.add(cb); return () => beforePlayListeners.delete(cb); },
    onMetadata(cb) { metadataListeners.add(cb); return () => metadataListeners.delete(cb); },
    onEvent(cb) { listeners.add(cb); return () => listeners.delete(cb); },
    dispose() { wanted = false; pending = null; destroy(); container = null; listeners.clear(); metadataListeners.clear(); beforePlayListeners.clear(); },
  };
}
