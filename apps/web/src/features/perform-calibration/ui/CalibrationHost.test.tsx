// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { t } from "@/shared/lib/i18n";
import { closeCalibration, openCalibration } from "../model/dialog";
import { CalibrationHost } from "./CalibrationHost";
import { CalibrationSettingsRow } from "./CalibrationSettingsRow";

vi.mock("@/entities/voice", () => ({ useInputDevices: () => ({ selectedId: "usb" }), openMicrophoneStream: vi.fn() }));
afterEach(() => { cleanup(); closeCalibration(null); localStorage.clear(); vi.unstubAllEnvs(); });
describe("calibration public API", () => {
  it("opens for F9 and resolves null on cancellation", async () => {
    vi.stubEnv("VITE_FEATURE_PERFORM", "true");
    render(<CalibrationHost now={() => 42} />);
    let result!: Promise<unknown>;
    act(() => { result = openCalibration({ inputDeviceId: "usb" }); });
    expect(screen.getByRole("dialog")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: t("common.close") }));
    expect(await result).toBeNull();
  });
  it("unmount cancels pending F9 requests", async () => {
    vi.stubEnv("VITE_FEATURE_PERFORM", "true");
    const view = render(<CalibrationHost now={() => 42} />);
    let result!: Promise<unknown>;
    act(() => { result = openCalibration({}); });
    view.unmount();
    expect(await result).toBeNull();
  });
  it("feature off hides settings, dialog and hook; API returns null", async () => {
    vi.stubEnv("VITE_FEATURE_PERFORM", "false");
    render(<><CalibrationHost now={() => 42} /><CalibrationSettingsRow /></>);
    expect(await openCalibration({})).toBeNull();
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(screen.queryByRole("button", { name: t("performCalibration.recalibrate") })).toBeNull();
    expect("__loftCalibration" in globalThis).toBe(false);
  });
});
