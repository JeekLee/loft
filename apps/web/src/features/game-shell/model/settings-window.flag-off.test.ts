import { afterEach, expect, it, vi } from "vitest";
import { activeWindowStore } from "./active-window";
import { openSettings } from "./settings-window";

vi.mock("@/shared/config/features", () => ({ features: { uiV2: false } }));
afterEach(() => activeWindowStore.setState({ active: null }));
it("does not open the unfinished window when UI v2 is off", () => {
  openSettings("account");
  expect(activeWindowStore.getState().active).toBeNull();
});
