// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { beforeEach, afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";

import { createPerform, PerformProvider } from "@/entities/perform";
import { createUploadMock } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { QueueAddDialog } from "./QueueAddDialog";

beforeEach(stubChromiumCapabilities);

vi.mock("@/shared/config/features", () => ({ features: { perform: true } }));
const ROOM = "room";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
});
afterAll(() => server.close());

function setup() {
  const uploads = createUploadMock({ uploads: [{}] });
  // Use the library's generated DTO fixtures, replacing only lyrics kind.
  const entries = uploads.items();
  const first = entries[0]!;
  server.use(
    http.get("*/api/me/uploads", () =>
      HttpResponse.json({
        items: [
          { ...first, id: "lrc", title: "LRC song", lyricsKind: "LRC" },
          { ...first, id: "text", title: "Text song", lyricsKind: "TEXT" },
        ],
        usedBytes: 1,
        limitBytes: 200000000,
      }),
    ),
  );
  let latency: number | null = null;
  let finish!: (saved: boolean) => void;
  const open = vi.fn(
    () =>
      new Promise<boolean>((resolve) => {
        finish = resolve;
      }),
  );
  const perform = createPerform({ getLatency: () => latency, open });
  const close = vi.fn();
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <PerformProvider perform={perform}>
          <QueueAddDialog studioId={ROOM} onClose={close} />
        </PerformProvider>
      </QueryClientProvider>
    </MemoryRouter>,
  );
  fireEvent.click(screen.getByRole("tab", { name: t("playback.add.uploadsTab") }));
  return {
    open,
    close,
    finish: (saved: boolean) => {
      if (saved) latency = 120;
      finish(saved);
    },
  };
}

describe("perform queue add", () => {
  it("disables non-LRC, opens calibration BEFORE selecting and posts perform only after a saved value", async () => {
    let body: unknown;
    server.use(
      http.post("*/api/studios/room/queue", async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({ id: "song" }, { status: 201 });
      }),
    );
    const s = setup();
    const checkbox = (await screen.findByRole("checkbox", {
      name: t("perform.add.label", { title: "LRC song" }),
    })) as HTMLInputElement;
    const disabled = screen.getByRole("checkbox", {
      name: t("perform.add.label", { title: "Text song" }),
    }) as HTMLInputElement;
    expect(disabled.disabled).toBe(true);
    expect(disabled.closest("label")?.title).toBe(t("perform.add.needsLrc"));
    fireEvent.click(checkbox);
    expect(s.open).toHaveBeenCalledTimes(1);
    expect(checkbox.checked).toBe(false);
    s.finish(true);
    await waitFor(() => expect(checkbox.checked).toBe(true));
    fireEvent.click(
      screen.getByRole("button", {
        name: t("playback.add.addUpload", { title: "LRC song" }),
      }),
    );
    await waitFor(() =>
      expect(body).toEqual({
        source: "UPLOAD",
        uploadId: "lrc",
        perform: true,
      }),
    );
    expect(s.close).toHaveBeenCalledTimes(1);
  });
  it("keeps perform off after calibration is cancelled", async () => {
    const s = setup();
    const checkbox = (await screen.findByRole("checkbox", {
      name: t("perform.add.label", { title: "LRC song" }),
    })) as HTMLInputElement;
    fireEvent.click(checkbox);
    s.finish(false);
    await waitFor(() => expect(checkbox.disabled).toBe(false));
    expect(checkbox.checked).toBe(false);
  });
});

it("surfaces unexpected calibration rejection and keeps perform off (distinct from cancellation)", async () => {
  const s = setup();
  s.open.mockRejectedValueOnce(new Error("calibration device failed"));
  const checkbox = (await screen.findByRole("checkbox", {
    name: t("perform.add.label", { title: "LRC song" }),
  })) as HTMLInputElement;
  fireEvent.click(checkbox);
  await waitFor(() => expect(screen.getByRole("alert").textContent).toBe(t("perform.add.calibrationFailed")));
  expect(checkbox.checked).toBe(false);
  expect(checkbox.disabled).toBe(false);
});

it("touch-primary disables performing and never opens calibration, but allows normal upload queueing", async () => {
  vi.stubGlobal("matchMedia", (query: string) => ({ matches: query === "(pointer: coarse)", addEventListener: vi.fn(), removeEventListener: vi.fn() }));
  let body: unknown;
  server.use(http.post("*/api/studios/room/queue", async ({ request }) => { body = await request.json(); return HttpResponse.json({ id: "song" }, { status: 201 }); }));
  const { open } = setup();
  const checkbox = await screen.findByRole("checkbox", { name: t("perform.add.label", { title: "LRC song" }) }) as HTMLInputElement;
  expect(checkbox.disabled).toBe(true);
  expect(screen.getAllByText(t("perform.phoneOnly")).length).toBeGreaterThan(0);
  fireEvent.click(checkbox);
  expect(open).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: t("playback.add.addUpload", { title: "LRC song" }) }));
  await waitFor(() => expect(body).toEqual({ source: "UPLOAD", uploadId: "lrc" }));
  vi.unstubAllGlobals();
});

it("missing performing APIs disables the mark and skips calibration on desktop", async () => {
  vi.stubGlobal("RTCRtpSender", undefined);
  const { open } = setup();
  const checkbox = await screen.findByRole("checkbox", { name: t("perform.add.label", { title: "LRC song" }) }) as HTMLInputElement;
  expect(checkbox.disabled).toBe(true);
  expect(screen.getAllByText(t("perform.phoneOnly")).length).toBeGreaterThan(0);
  fireEvent.click(checkbox);
  expect(open).not.toHaveBeenCalled();
});
