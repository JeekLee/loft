import { expect, it } from "vitest";
import { markerPulse } from "./quest-marker";
it("pulses only a visible unread marker with motion allowed", () => {
  expect(markerPulse(true, false)).toEqual({ animate: true, alpha: 0.72, duration: 700 });
  expect(markerPulse(true, true)).toEqual({ animate: false, alpha: 1, duration: 700 });
  expect(markerPulse(false, false).animate).toBe(false);
});
