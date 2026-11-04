import { type QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { type ReactNode, useEffect, useState } from "react";
import { I18nextProvider } from "react-i18next";

import { viewerQueryKey } from "@/entities/viewer";
import { createBrowserVoice, installVoiceDebugHook, type Voice, VoiceProvider } from "@/entities/voice";
import { createWorld, type World, WorldProvider } from "@/entities/world";
import { clientEnv } from "@/shared/config/client-env";
import { features } from "@/shared/config/features";
import { i18n } from "@/shared/lib/i18n";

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
}

/** Builds the voice session for a world (`null`: voice off). */
export type CreateVoice = (world: World, queryClient: QueryClient) => Voice | null;

/** Real clock, randomness, LiveKit and Web Audio are injected here. Off (no voice code runs) unless `features.voice`. */
const createDefaultVoice: CreateVoice = (world, queryClient) =>
  features.voice
    ? createBrowserVoice({
        positions: world.store,
        // 401/403 from the token endpoint: re-check the session; a 401 there sends the guard to /login.
        onUnauthorized: () => void queryClient.invalidateQueries({ queryKey: viewerQueryKey }),
        debug: !clientEnv.isProduction,
        random: Math.random,
      })
    : null;

function RealtimeConnection({
  createClient,
  world,
  voice,
}: {
  createClient: CreateRealtimeClient | null | undefined;
  world: World;
  voice: Voice | null;
}) {
  useRealtimeConnection(createClient, world, voice);
  return null;
}

/** `window.__loftVoice` for the voice e2e (V9), never in a production build. */
function useVoiceDebugHook(voice: Voice | null) {
  useEffect(() => (voice !== null && !clientEnv.isProduction ? installVoiceDebugHook(voice) : undefined), [voice]);
}

/**
 * App-wide providers (query client, i18n, the world, voice, realtime connection) are mounted here. The world
 * lives as long as the app: the person stays in the world while on settings (the server's 10 s grace
 * only starts when the socket closes), and a new socket re-joins it.
 */
export function Providers({ children, queryClient, createRealtimeClient, createVoice = createDefaultVoice }: ProvidersProps) {
  const [client] = useState(() => queryClient ?? createQueryClient());
  // The real clock is injected here (composition root) and nowhere else.
  const [world] = useState(() => createWorld({ now: () => Date.now() }));
  // Lives as long as the app, like the world: the realtime connection joins and leaves it (no dispose, so
  // StrictMode's effect replay cannot leave a disposed session behind).
  const [voice] = useState(() => createVoice(world, client));
  useVoiceDebugHook(voice);
  return (
    <QueryClientProvider client={client}>
      <I18nextProvider i18n={i18n}>
        <WorldProvider world={world}>
          <VoiceProvider voice={voice}>
            <RealtimeConnection createClient={createRealtimeClient} world={world} voice={voice} />
            {children}
          </VoiceProvider>
        </WorldProvider>
      </I18nextProvider>
    </QueryClientProvider>
  );
}
