import { expect, it } from "vitest";
import { AUTH_EXPIRED, AUTH_HARD_CLOSE, authClosePolicy } from "./auth-close";
it("keeps voice and mic during auth expiry reconnect, hard closes logout", () => {
  expect(authClosePolicy(AUTH_EXPIRED)).toEqual({ reconnect: true, refresh: true, keepVoice: true, keepMic: true });
  expect(authClosePolicy(AUTH_HARD_CLOSE)).toEqual({ reconnect: false, refresh: false, keepVoice: false, keepMic: false });
  expect(authClosePolicy(4409)).toBeUndefined();
});
