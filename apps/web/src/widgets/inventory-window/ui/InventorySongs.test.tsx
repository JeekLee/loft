// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { createUploadMock, createPlaybackMock } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { InventorySongs } from "./InventorySongs";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
});
afterAll(() => server.close());
const titles = Array.from({ length: 8 }, (_, i) => `song-${i}`);
function setup(studioId: string | null = "public-1") {
  const uploads = createUploadMock({
    uploads: titles.map((title, i) => ({
      id: `u${i}`,
      title,
      sizeBytes: i === 0 ? 50 * 1024 * 1024 : 1024 * 1024,
    })),
  });
  const playback = createPlaybackMock();
  server.use(...uploads.handlers, ...playback.handlers);
  render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { queries: { retry: false } } })
      }
    >
      <InventorySongs studioId={studioId} />
    </QueryClientProvider>,
  );
  return uploads;
}
it("uses one grid tab stop, arrows/Home/End select songs, Enter/Space enter detail", async () => {
  setup();
  const slots = await screen.findAllByRole("option");
  expect(slots.filter((slot) => slot.tabIndex === 0)).toHaveLength(1);
  slots[0]!.focus();
  fireEvent.keyDown(slots[0]!, { key: "ArrowRight" });
  expect(document.activeElement).toBe(slots[1]);
  fireEvent.keyDown(slots[1]!, { key: "ArrowDown" });
  expect(document.activeElement).toBe(slots[7]);
  fireEvent.keyDown(slots[7]!, { key: "Home" });
  expect(document.activeElement).toBe(slots[0]);
  fireEvent.keyDown(slots[0]!, { key: "End" });
  expect(document.activeElement).toBe(slots[7]);
  for (const key of ["Enter", " "]) {
    slots[7]!.focus();
    fireEvent.keyDown(slots[7]!, { key });
    expect(document.activeElement).toBe(
      screen.getByRole("button", { name: t("inventory.edit") }),
    );
  }
  expect(slots[7]!.getAttribute("aria-label")).toContain(titles[7]);
});
it("shows capacity and remaining space", async () => {
  setup();
  expect(await screen.findByText("57 / 200 MB")).toBeTruthy();
  expect(
    screen.getByText(t("inventory.remaining", { size: 143 })),
  ).toBeTruthy();
});
it("reuses edit and delete confirmation mutations", async () => {
  const uploads = setup();
  await screen.findAllByRole("option");
  fireEvent.click(screen.getByRole("button", { name: t("inventory.edit") }));
  fireEvent.change(await screen.findByLabelText(t("upload.form.songTitle")), {
    target: { value: "renamed" },
  });
  fireEvent.click(
    screen.getByRole("button", { name: t("upload.editor.save") }),
  );
  await waitFor(() => expect(uploads.items()[0]?.title).toBe("renamed"));
  await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  fireEvent.click(screen.getByRole("button", { name: t("upload.remove") }));
  expect(uploads.items()).toHaveLength(8);
  fireEvent.click(
    await screen.findByRole("button", { name: t("upload.delete.confirm") }),
  );
  await waitFor(() => expect(uploads.items()).toHaveLength(7));
});
it("adds selected upload through the existing queue API", async () => {
  setup();
  await screen.findAllByRole("option");
  const requests: unknown[] = [];
  server.events.on("request:start", async ({ request }) => {
    if (request.method === "POST" && request.url.includes("/queue"))
      requests.push(await request.clone().json());
  });
  fireEvent.click(screen.getByRole("button", { name: t("inventory.enqueue") }));
  await waitFor(() =>
    expect(requests).toEqual([{ source: "UPLOAD", uploadId: "u0" }]),
  );
});
it("disables queue addition with a reason outside studios", async () => {
  setup(null);
  await screen.findAllByRole("option");
  expect(
    (
      screen.getByRole("button", {
        name: t("inventory.enqueue"),
      }) as HTMLButtonElement
    ).disabled,
  ).toBe(true);
  expect(screen.getByText(t("inventory.noQueue"))).toBeTruthy();
});
