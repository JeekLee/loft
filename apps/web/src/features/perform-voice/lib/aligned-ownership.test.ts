import { afterEach, expect, it, vi } from "vitest";

import { createAlignedOwnership } from "./aligned-ownership";

afterEach(() => vi.useRealTimers());
function setup() {
  vi.useFakeTimers();
  const gain = vi.fn(), event = vi.fn(), status = vi.fn();
  const state = createAlignedOwnership(() => Date.now(), gain, event, status);
  const timer = setInterval(() => state.tick(), 5);
  return { state, gain, event, status, stop: () => clearInterval(timer) };
}
it("zero frames and unusable frames never mute ordinary voice", async () => {
  const s = setup();
  await vi.advanceTimersByTimeAsync(2000);
  expect(s.gain).not.toHaveBeenCalledWith(true);
  expect(s.event).toHaveBeenCalledWith("perform_align_starved");
  s.state.scheduled(0);
  s.state.played();
  expect(s.gain).not.toHaveBeenCalledWith(true);
  s.stop();
});
it("crosses over only at actual ring output after 200ms scheduled, restores within 1s, and resumes with hysteresis", async () => {
  const s = setup();
  for (let i = 0; i < 10; i++) { s.state.scheduled(960); await vi.advanceTimersByTimeAsync(20); }
  expect(s.gain).not.toHaveBeenCalled();
  s.state.played(); expect(s.gain).toHaveBeenLastCalledWith(true);
  await vi.advanceTimersByTimeAsync(1000);
  expect(s.gain).toHaveBeenLastCalledWith(false);
  for (let i = 0; i < 190; i++) { s.state.scheduled(960); s.state.played(); await vi.advanceTimersByTimeAsync(20); }
  expect(s.gain.mock.calls.filter(([v]) => v)).toHaveLength(1);
  for (let i = 0; i < 26; i++) { s.state.scheduled(960); s.state.played(); await vi.advanceTimersByTimeAsync(20); }
  expect(s.gain.mock.calls.filter(([v]) => v)).toHaveLength(2);
  expect(s.event).toHaveBeenCalledWith("perform_align_resumed");
  s.stop();
});
it("broken recovery continuity resets the 500ms requirement", async () => {
  const s = setup();
  await vi.advanceTimersByTimeAsync(5100);
  for (let i = 0; i < 20; i++) { s.state.scheduled(960); await vi.advanceTimersByTimeAsync(20); }
  await vi.advanceTimersByTimeAsync(150);
  for (let i = 0; i < 20; i++) { s.state.scheduled(960); s.state.played(); await vi.advanceTimersByTimeAsync(20); }
  expect(s.gain).not.toHaveBeenCalledWith(true);
  s.stop();
});
it("intentional drain and inaudibility do not emit starvation", async () => {
  const s = setup();
  s.state.drain(); await vi.advanceTimersByTimeAsync(2000);
  expect(s.event).not.toHaveBeenCalled(); s.stop();
  const other = setup(); other.state.audible(false);
  await vi.advanceTimersByTimeAsync(2000);
  expect(other.event).not.toHaveBeenCalled(); other.stop();
});

it("restores ordinary gain if scheduled acknowledgements continue but actual ring output stalls", async () => {
  const s = setup(); s.state.scheduled(9600); s.state.played();
  expect(s.gain).toHaveBeenLastCalledWith(true);
  for (let i = 0; i < 51; i++) { s.state.scheduled(960); await vi.advanceTimersByTimeAsync(20); }
  expect(s.gain).toHaveBeenLastCalledWith(false); s.stop();
});

it("keeps startup pending for 3s, publishes zero-frame fallback, and clears on confirmed recovery", async () => {
  const s = setup();
  await vi.advanceTimersByTimeAsync(2995);
  expect(s.status).not.toHaveBeenCalledWith("fallback");
  await vi.advanceTimersByTimeAsync(5);
  expect(s.status).toHaveBeenLastCalledWith("fallback");
  for (let i = 0; i < 26; i++) { s.state.scheduled(960); s.state.played(); await vi.advanceTimersByTimeAsync(20); }
  expect(s.status).toHaveBeenLastCalledWith("aligned");
  await vi.advanceTimersByTimeAsync(1000);
  expect(s.status).toHaveBeenLastCalledWith("fallback");
  s.stop();
});
it("suspends alignment warnings while inaudible or intentionally draining", async () => {
  const s = setup();
  s.state.audible(false);
  await vi.advanceTimersByTimeAsync(4000);
  expect(s.status).not.toHaveBeenCalledWith("fallback");
  s.state.audible(true);
  await vi.advanceTimersByTimeAsync(2995);
  expect(s.status).not.toHaveBeenCalledWith("fallback");
  s.state.drain();
  await vi.advanceTimersByTimeAsync(4000);
  expect(s.status).not.toHaveBeenCalledWith("fallback");
  s.stop();
});
