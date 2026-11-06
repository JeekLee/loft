export { nextReconnectDelay } from "./backoff";
export { type ClockSample, estimateClockOffset } from "./clock";
export {
  createSocketClient,
  HIDDEN_PONG_TIMEOUT_MS,
  HIDDEN_PROBE_GRACE_MS,
  REPLACED_CLOSE_CODE,
  type SocketClient,
  type SocketClientOptions,
  type SocketRejection,
  type SocketStatus,
  UNAUTHENTICATED_CLOSE_CODE,
} from "./socket-client";
