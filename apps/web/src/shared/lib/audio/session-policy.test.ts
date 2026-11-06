import { expect, it, vi } from "vitest";
import { AUDIO_SESSION_POLICY, configureAudioSession } from "./session-policy";

it("leaves capture-aware automatic routing untouched and detects optional Audio Session support", () => {
  const set = vi.fn();
  const audioSession = { get type() { return "auto"; }, set type(value: string) { set(value); } };
  expect(AUDIO_SESSION_POLICY).toBe("auto");
  configureAudioSession({ audioSession }); expect(set).not.toHaveBeenCalled();
  configureAudioSession({}, "play-and-record");
  configureAudioSession({ audioSession }, "play-and-record"); expect(set).toHaveBeenCalledWith("play-and-record");
  expect(() => configureAudioSession({ audioSession: { set type(_: string) { throw new Error("unsupported"); } } }, "play-and-record")).not.toThrow();
});
