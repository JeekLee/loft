import { type QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { type ReactNode, useEffect, useState } from "react";
import { I18nextProvider } from "react-i18next";

import { useConnectionStore } from "@/entities/connection";
import { createPerform, type Perform, type PerformCalibration, PerformProvider } from "@/entities/perform";
import { createCachedFetchMedia, PlaybackProvider } from "@/entities/playback";
import { viewerQueryKey } from "@/entities/viewer";
import { createBrowserVoice, installVoiceDebugHook, type Voice, VoiceProvider } from "@/entities/voice";
import { createWorld, type World, WorldProvider } from "@/entities/world";
import { CalibrationHost } from "@/features/perform-calibration";
import { clientEnv } from "@/shared/config/client-env";
import { features } from "@/shared/config/features";
import { detectBrowserSupport } from "@/shared/lib/browser-support";
import { i18n } from "@/shared/lib/i18n";

import { createBrowserPerformAudio, createBrowserPerformCalibration, type PerformVoicePorts } from "./perform-adapters";
import type { PerformAudioPorts } from "./perform-binding";
import { type AppPlayback, createBrowserPlayback, installPlaybackDebugHook } from "./playback-binding";
import { installPerformTrace } from "./perform-test-trace";
import { installPerformTestHooks } from "./perform-test-hooks";
import { BulletinFeed } from "./bulletin-feed";
import { createQueryClient } from "./query-client";
import { type CreateRealtimeClient, useRealtimeConnection } from "./realtime-connection";

interface ProvidersProps {
  children: ReactNode;
  /** Tests pass their own client; the app creates one. */
  queryClient?: QueryClient;
  /** `null` disables the socket (tests). */
  createRealtimeClient?: CreateRealtimeClient | null;
  /** Tests pass their own (or `null`); the app creates the LiveKit one when `features.voice` is on. */
  createVoice?: CreateVoice;
  /** F7 transport remains injectable until it merges; F5/F6/F8 use their real modules. */
  performVoice?: PerformVoicePorts;
  performCalibration?: PerformCalibration;
}

/** Builds the voice session for a world (`null`: voice off). */
export type CreateVoice = (world: World, queryClient: QueryClient) => Voice | null;

/** Real clock, randomness, LiveKit and Web Audio are injected here. Off (no voice code runs) unless `features.voice`. */
const createDefaultVoice: CreateVoice = (world, queryClient) =>
  features.voice && detectBrowserSupport(globalThis).voice.supported
    ? createBrowserVoice({
        positions: world.store,
        // 401/403 from the token endpoint: re-check the session; a 401 there sends the guard to /login.
        onUnauthorized: () => void queryClient.invalidateQueries({ queryKey: viewerQueryKey }),
        debug: !clientEnv.isProduction,
        random: Math.random,
      })
    : null;

/**
 * M5 playback (ruling R16): the synced player engine, or `null` when `features.playback` is off (no playback code
 * runs, no audio, no RequestPlayback). Real clock and the socket's clock offset are injected here.
 */
const createDefaultPlayback = (queryClient: QueryClient): AppPlayback | null => {
  if (!features.playback) return null;
  const now = () => Date.now();
  const clockOffset = () => useConnectionStore.getState().clockOffsetMs;
  return createBrowserPlayback({
    now,
    clockOffset,
    // One GET …/media per item, shared with the now-playing panel's cover and lyrics (P8 review M4), fresh on the
    // server clock like the engine's refresh (re-review N1).
    fetchMedia: createCachedFetchMedia(queryClient, () => now() + (clockOffset() ?? 0)),
  });
};

function RealtimeConnection({
  createClient,
  world,
  voice,
  playback,
  perform,
  performAudio,
}: {
  createClient: CreateRealtimeClient | null | undefined;
  world: World;
  voice: Voice | null;
  playback: AppPlayback | null;
  perform: Perform | null;
  performAudio?: PerformAudioPorts;
}) {
  useRealtimeConnection(createClient, world, voice, playback, perform, performAudio);
  return null;
}

/** `window.__loftVoice` for the voice e2e (V9), never in a production build. */
function useVoiceDebugHook(voice: Voice | null) {
  useEffect(() => (voice !== null && !clientEnv.isProduction ? installVoiceDebugHook(voice) : undefined), [voice]);
}

/** `window.__loftPlayback` for the playback e2e (P10), never in a production build. */
function usePlaybackDebugHook(playback: AppPlayback | null) {
  useEffect(
    () => (playback !== null && !clientEnv.isProduction ? installPlaybackDebugHook(playback.session) : undefined),
    [playback],
  );
}

/**
 * App-wide providers (query client, i18n, the world, voice, realtime connection) are mounted here. The world
 * lives as long as the app: the person stays in the world while on settings (the server's 10 s grace
 * only starts when the socket closes), and a new socket re-joins it.
 */
export function Providers({
  children,
  queryClient,
  createRealtimeClient,
  createVoice = createDefaultVoice,
  performVoice,
  performCalibration,
}: ProvidersProps) {
  const [client] = useState(() => queryClient ?? createQueryClient());
  // The real clock is injected here (composition root) and nowhere else.
  const [world] = useState(() => createWorld({ now: () => Date.now() }));
  // Lives as long as the app, like the world: the realtime connection joins and leaves it (no dispose, so
  // StrictMode's effect replay cannot leave a disposed session behind).
  const [voice] = useState(() => createVoice(world, client));
  useVoiceDebugHook(voice);
  // Lives as long as the app, like voice; the realtime connection binds it to each socket.
  const [playback] = useState(() => createDefaultPlayback(client));
  usePlaybackDebugHook(playback);
  useEffect(() => {
    if (!clientEnv.isDev || !features.perform || !playback) return;
    const offHook = installPerformTestHooks(playback.session), offTrace = installPerformTrace(playback.session, voice);
    return () => { offTrace(); offHook(); };
  }, [playback, voice]);
  const [perform] = useState(() => (features.perform ? createPerform(performCalibration ?? createBrowserPerformCalibration(voice)) : null));
  const [performAudio] = useState(() => features.perform && playback ? createBrowserPerformAudio(playback.session, voice, performVoice) : undefined);
  return (
    <QueryClientProvider client={client}>
      <I18nextProvider i18n={i18n}>
        <WorldProvider world={world}>
          <VoiceProvider voice={voice}>
            <PlaybackProvider playback={playback?.session ?? null}>
              <PerformProvider perform={perform}>
                <RealtimeConnection
                  createClient={createRealtimeClient}
                  world={world}
                  voice={voice}
                  playback={playback}
                  perform={perform}
                  performAudio={performAudio}
                />
                {clientEnv.features.perform ? <CalibrationHost now={() => Date.now()} /> : null}
                <BulletinFeed />
                {children}
              </PerformProvider>
            </PlaybackProvider>
          </VoiceProvider>
        </WorldProvider>
      </I18nextProvider>
    </QueryClientProvider>
  );
}
