import { IS_PRODUCTION_BUILD } from "@/shared/config/client-env";

import { detectBrowserSupport, type PerformListenPath } from "@/shared/lib/browser-support";

/** I1 owns capability policy; this adapter adds only non-production acceptance levers. */
export function receiverPath(): PerformListenPath {
  if (!IS_PRODUCTION_BUILD && (globalThis as { __loftTestScriptReceiver?: boolean }).__loftTestScriptReceiver &&
    typeof (globalThis as { RTCRtpScriptTransform?: unknown }).RTCRtpScriptTransform === "function") return "script-transform";
  return detectBrowserSupport(globalThis).performListen.path;
}
export function earlyReceiverEnabled(): boolean {
  return IS_PRODUCTION_BUILD || !(globalThis as { __loftTestLateScriptReceiver?: boolean }).__loftTestLateScriptReceiver;
}
