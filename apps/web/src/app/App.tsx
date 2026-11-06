import { useState } from "react";
import { RouterProvider } from "react-router";

import { UnsupportedBrowserPage } from "@/pages/unsupported-browser";
import { type BrowserGlobals, detectBrowserSupport } from "@/shared/lib/browser-support";

import { Providers } from "./providers";
import { createAppRouter } from "./router";

/** Capability injection is for tests/stories; production always inspects the real globals. */
export function App({ browserGlobals = globalThis as BrowserGlobals }: { browserGlobals?: BrowserGlobals }) {
  if (!detectBrowserSupport(browserGlobals).core.supported) return <UnsupportedBrowserPage />;
  return <SupportedApp />;
}

function SupportedApp() {
  const [router] = useState(createAppRouter);
  return (
    <Providers>
      <RouterProvider router={router} />
    </Providers>
  );
}
