// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { t } from "@/shared/lib/i18n";
import { PhotoEditor } from "./PhotoEditor";
const studioId = "room";
const mocks = vi.hoisted(() => ({
  upload: vi.fn(async () => ({ version: 2 })),
  remove: vi.fn(async () => undefined),
  dispose: vi.fn(),
  finalRender: vi.fn(() => ({ toDataURL: () => "data:image/png;base64,final" })),
  render: vi.fn<(...args: unknown[]) => { toDataURL(): string }>(() => ({ toDataURL: () => "data:image/png;base64,crop" })),
}));
vi.mock("../lib/browser-photo", () => ({
  readLocalPhoto: async () => ({ data: { width: 240, height: 120 }, url: "blob:local", dispose: mocks.dispose }),
  renderPhoto: mocks.finalRender,
  renderInteractivePhoto: mocks.render,
  photoPng: async () => new Blob(["processed"], { type: "image/png" }),
}));
vi.mock("@/shared/api/studio", () => ({ studioApi: { uploadDoorPhoto: mocks.upload, deleteDoorPhoto: mocks.remove } }));
vi.mock("@/entities/studio", () => ({ refetchMyStudio: vi.fn(), studioInfoQueryKey: () => ["studio"] }));
afterEach(() => { cleanup(); vi.clearAllMocks(); });
function setup() {
  const client = new QueryClient();
  render(<QueryClientProvider client={client}><PhotoEditor studioId={studioId} version={1} name="room" /></QueryClientProvider>);
}
async function pick() {
  fireEvent.change(screen.getByLabelText(t("management.photo.pick")), { target: { files: [new File(["local"], "local.png", { type: "image/png" })] } });
  return screen.findByRole("group", { name: t("management.photo.position") });
}
it.each(["mouse", "touch"])("updates the live crop with zoom buttons, keys and %s drag, and uploads only on save", async (pointerType) => {
  setup();
  const crop = await pick();
  fireEvent.click(screen.getByRole("button", { name: t("management.photo.zoomIn") }));
  expect(screen.getByText("110%")).toBeTruthy();
  fireEvent.keyDown(crop, { key: "+" });
  expect(screen.getByText("120%")).toBeTruthy();
  fireEvent.keyDown(crop, { key: "-" });
  fireEvent.keyDown(crop, { key: "ArrowRight" });
  expect(screen.getByText(t("management.photo.positionValue", { x: 10, y: 0 }))).toBeTruthy();
  Object.defineProperty(crop, "clientWidth", { value: 240 });
  crop.setPointerCapture = vi.fn();
  // jsdom does not provide PointerEvent; MouseEvent carries the shared coordinate fields.
  const down = new MouseEvent("pointerdown", { bubbles: true, button: 0, clientX: 120, clientY: 60 });
  Object.defineProperty(down, "pointerType", { value: pointerType });
  fireEvent(crop, down);
  fireEvent(crop, new MouseEvent("pointermove", { bubbles: true, clientX: 100, clientY: 60 }));
  fireEvent(crop, new MouseEvent("pointerup", { bubbles: true }));
  expect(mocks.render.mock.lastCall?.[2]).toBeGreaterThan(0.1);
  expect(mocks.upload).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: t("management.photo.upload") }));
  await waitFor(() => expect(mocks.upload).toHaveBeenCalledOnce());
  expect(await screen.findByText(t("management.photo.saved"))).toBeTruthy();
});
it("cancel and leaving dispose the local photo without uploading", async () => {
  setup(); await pick();
  fireEvent.click(screen.getByRole("button", { name: t("computer.cancel") }));
  expect(mocks.upload).not.toHaveBeenCalled();
  expect(screen.getByAltText(t("management.photo.currentAlt"))).toBeTruthy();
  await pick(); cleanup();
  expect(mocks.upload).not.toHaveBeenCalled();
  expect(mocks.dispose).toHaveBeenCalledTimes(2);
});

it("defers full-source work until interaction settles and cancels it when leaving", async () => {
  setup();
  const crop = await pick();
  vi.useFakeTimers();
  try {
    for (let n = 0; n < 10; n++) {
      fireEvent.keyDown(crop, { key: "ArrowRight" });
      vi.advanceTimersByTime(100);
    }
    expect(mocks.finalRender).not.toHaveBeenCalled();
    expect(mocks.render.mock.calls.length).toBeGreaterThan(1);
    act(() => vi.advanceTimersByTime(150));
    expect(mocks.finalRender).toHaveBeenCalledOnce();
    // A new move cancels the previous pending export, including on unmount.
    fireEvent.keyDown(crop, { key: "ArrowLeft" });
    cleanup();
    vi.advanceTimersByTime(1000);
    expect(mocks.finalRender).toHaveBeenCalledOnce();
  } finally {
    vi.useRealTimers();
  }
});
