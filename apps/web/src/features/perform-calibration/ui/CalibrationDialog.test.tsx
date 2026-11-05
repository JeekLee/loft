// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { t } from "@/shared/lib/i18n";
import { CalibrationDialog } from "./CalibrationDialog";
import type { CalibrationMeasurement } from "../lib/measurement";

afterEach(() => { cleanup(); localStorage.clear(); });
function setup(measure = vi.fn(async () => 113 as number | null)) {
  const session: CalibrationMeasurement = { measure, estimate: () => 37, dispose: vi.fn() };
  const factory = vi.fn(() => session);
  const onClose = vi.fn();
  const devices = { inputDeviceId: "usb" };
  render(<CalibrationDialog devices={devices} now={() => 42} createMeasurement={factory} onClose={onClose} />);
  return { factory, session, onClose };
}
describe("calibration dialog", () => {
  it("waits for Start, measures and saves success", async () => {
    let resolve!: (value: number | null) => void;
    const measure = vi.fn(() => new Promise<number | null>((done) => { resolve = done; }));
    const { factory, onClose } = setup(measure);
    expect(screen.getByText(t("performCalibration.instruction"))).toBeTruthy();
    expect(factory).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: t("performCalibration.start") }));
    expect(screen.getByText(t("performCalibration.measuring"))).toBeTruthy();
    expect(screen.getByRole("button", { name: t("performCalibration.skip") }).hasAttribute("disabled")).toBe(true);
    await act(async () => resolve(113));
    expect(screen.getByText(t("performCalibration.success", { ms: 113 }))).toBeTruthy();
    expect(JSON.parse(localStorage.getItem("loft.perform.latency.v1:usb|default")!)).toEqual({ latencyMs: 113, measuredAt: 42, method: "loopback" });
    fireEvent.click(screen.getByRole("button", { name: t("common.close") }));
    expect(onClose).toHaveBeenCalledWith({ latencyMs: 113, measuredAt: 42, method: "loopback" });
  });
  it("failure allows retry", async () => {
    const measure = vi.fn().mockResolvedValueOnce(null).mockResolvedValueOnce(37);
    setup(measure);
    fireEvent.click(screen.getByRole("button", { name: t("performCalibration.start") }));
    await screen.findByText(t("performCalibration.failed"));
    fireEvent.click(screen.getByRole("button", { name: t("performCalibration.retry") }));
    await screen.findByText(t("performCalibration.success", { ms: 37 }));
    expect(measure).toHaveBeenCalledTimes(2);
  });
  it("skip stores an estimate, without asking for microphone permission", async () => {
    const { session } = setup();
    fireEvent.click(screen.getByRole("button", { name: t("performCalibration.skip") }));
    await screen.findByText(t("performCalibration.estimate"));
    expect(session.measure).not.toHaveBeenCalled();
    expect(JSON.parse(localStorage.getItem("loft.perform.latency.v1:usb|default")!).method).toBe("estimate");
  });
  it("closing during measurement aborts and disposes without saving", async () => {
    const { session, onClose } = setup(vi.fn(() => new Promise(() => {})));
    fireEvent.click(screen.getByRole("button", { name: t("performCalibration.start") }));
    const signal = vi.mocked(session.measure).mock.calls[0]![0];
    fireEvent.click(screen.getByRole("button", { name: t("common.close") }));
    expect(signal.aborted).toBe(true);
    expect(onClose).toHaveBeenCalledWith(null);
    await waitFor(() => expect(session.dispose).toHaveBeenCalled());
    expect(localStorage.length).toBe(0);
  });
});
