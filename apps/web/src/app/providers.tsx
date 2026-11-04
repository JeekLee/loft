import { type QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";
import { I18nextProvider } from "react-i18next";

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

function RealtimeConnection({ createClient }: { createClient: CreateRealtimeClient | null | undefined }) {
  useRealtimeConnection(createClient);
  return null;
}

/** App-wide providers (query client, i18n, realtime connection) are mounted here. */
export function Providers({ children, queryClient, createRealtimeClient }: ProvidersProps) {
  const [client] = useState(() => queryClient ?? createQueryClient());
  return (
    <QueryClientProvider client={client}>
      <I18nextProvider i18n={i18n}>
        <RealtimeConnection createClient={createRealtimeClient} />
        {children}
      </I18nextProvider>
    </QueryClientProvider>
  );
}
