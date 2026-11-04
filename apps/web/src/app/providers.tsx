import type { ReactNode } from "react";
import { I18nextProvider } from "react-i18next";

import { i18n } from "@/shared/lib/i18n";

import { useRealtimeConnection } from "./realtime-connection";

interface ProvidersProps {
  children: ReactNode;
}

/** App-wide providers (query client, i18n, stores) are mounted here. */
export function Providers({ children }: ProvidersProps) {
  useRealtimeConnection();
  return <I18nextProvider i18n={i18n}>{children}</I18nextProvider>;
}
