// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { t } from "@/shared/lib/i18n";

import { clearToasts, showToast, TOAST_MS, Toaster } from "./index";

afterEach(() => {
  cleanup();
  clearToasts();
  vi.useRealTimers();
});

describe("Toaster", () => {
  it("shows toasts in a polite live region and closes them after a while", () => {
    vi.useFakeTimers();
    render(<Toaster />);
    act(() => void showToast("안녕"));
    const region = screen.getByRole("status");
    expect(region.getAttribute("aria-live")).toBe("polite");
    expect(region.textContent).toContain("안녕");
    act(() => vi.advanceTimersByTime(TOAST_MS));
    expect(region.textContent).not.toContain("안녕");
  });

  it("closes with its button and keeps only the newest", () => {
    render(<Toaster />);
    act(() => {
      for (const text of ["a1", "a2", "a3", "a4"]) showToast(text);
    });
    const region = screen.getByRole("status");
    expect(region.textContent).not.toContain("a1");
    expect(region.textContent).toContain("a4");
    fireEvent.click(screen.getAllByRole("button", { name: t("common.dismiss") })[0]!);
    expect(region.textContent).not.toContain("a4");
  });
});
