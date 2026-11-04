import type { ReactNode } from "react";

interface ProvidersProps {
  children: ReactNode;
}

/** App-wide providers (query client, i18n, stores) are mounted here. */
export function Providers({ children }: ProvidersProps) {
  return <>{children}</>;
}
