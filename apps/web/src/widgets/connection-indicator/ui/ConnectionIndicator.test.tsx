// @vitest-environment jsdom
import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";

import { useConnectionStore } from "@/entities/connection";
import { t } from "@/shared/lib/i18n";

import { ConnectionIndicator } from "./ConnectionIndicator";

afterEach(() => {
  cleanup();
  useConnectionStore.setState({ status: "closed", clockOffsetMs: null });
});

describe("ConnectionIndicator (M2b: the pill shows only the connection state)", () => {
  it.each([
    ["open", "연결됨"],
    ["connecting", "연결 중…"],
    ["closed", "끊김"],
  ] as const)("%s → %s, nothing else", (status, text) => {
    useConnectionStore.setState({ status, clockOffsetMs: 833 });
    render(<ConnectionIndicator />);
    const pill = screen.getByTestId("connection-indicator");
    expect(pill.textContent).toBe(text);
    expect(pill.textContent).toBe(t(`connection.status.${status}`));
  });

  it("never shows the clock offset, before or after it is measured", () => {
    render(<ConnectionIndicator />);
    act(() => useConnectionStore.getState().setClockOffset(833));
    const pill = screen.getByTestId("connection-indicator");
    expect(pill.textContent).not.toMatch(/오프셋|833/);
  });
});
