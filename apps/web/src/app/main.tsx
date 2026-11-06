import { StrictMode } from "react";
import { createRoot } from "react-dom/client";

import { type BrowserGlobals, detectBrowserSupport } from "@/shared/lib/browser-support";

import { App } from "./App";
import "./styles.css";

const container = document.getElementById("root");
if (!container) {
  throw new Error("Missing #root element");
}

// Dev without the server only; `__LOFT_DEV_MOCKS__` is a literal `false` in a build, so the mocks are dropped.
if (__LOFT_DEV_MOCKS__ && detectBrowserSupport(globalThis as BrowserGlobals).core.supported) {
  await import("./dev-mocks").then((mocks) => mocks.startDevMocks());
}

createRoot(container).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
