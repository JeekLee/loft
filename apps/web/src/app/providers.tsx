import { type QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";
import { I18nextProvider } from "react-i18next";

import { createWorld, type World, WorldProvider } from "@/entities/world";
import { i18n } from "@/shared/lib/i18n";

import { createQueryClient } from "./query-client";
import { type CreateRealtimeClient, useRealtimeConnection } from "./realtime-connection";

interface ProvidersProps {
  children: ReactNode;
  /** Tests pass their own client; the app creates one. */
  queryClient?: QueryClient;
  /** `null` disables the socket (tests). */
  createRealtimeClient?: CreateRealtimeClient | null;
}

function RealtimeConnection({ createClient, world }: { createClient: CreateRealtimeClient | null | undefined; world: World }) {
  useRealtimeConnection(createClient, world);
  return null;
}

/**
 * App-wide providers (query client, i18n, the world, realtime connection) are mounted here. The world
 * lives as long as the app: the person stays in the world while on settings (the server's 10 s grace
 * only starts when the socket closes), and a new socket re-joins it.
 */
export function Providers({ children, queryClient, createRealtimeClient }: ProvidersProps) {
  const [client] = useState(() => queryClient ?? createQueryClient());
  // The real clock is injected here (composition root) and nowhere else.
  const [world] = useState(() => createWorld({ now: () => Date.now() }));
  return (
    <QueryClientProvider client={client}>
      <I18nextProvider i18n={i18n}>
        <WorldProvider world={world}>
          <RealtimeConnection createClient={createRealtimeClient} world={world} />
          {children}
        </WorldProvider>
      </I18nextProvider>
    </QueryClientProvider>
  );
}
