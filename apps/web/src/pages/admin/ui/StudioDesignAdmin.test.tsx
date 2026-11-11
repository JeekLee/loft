// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { PublicStudiosTab } from "./PublicStudiosTab";
const flags = vi.hoisted(() => ({ studioDesigns: true }));
vi.mock("@/shared/config/features", () => ({ features: flags }));
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); flags.studioDesigns = true; });
afterAll(() => server.close());
function setup() {
  let design = "default";
  const puts: unknown[] = [];
  server.use(
    http.get("*/api/admin/studios", () => HttpResponse.json([{ id: "public", name: "공개 작업실", kind: "PUBLIC", design }])),
    http.get("*/api/studios/public/playback", () => HttpResponse.json({ nowPlaying: null, upcoming: [], listenerDelayMs: 800 })),
    http.put("*/api/admin/studios/public/design", async ({ request }) => {
      const body = await request.json() as { design: string }; puts.push(body); design = body.design;
      return HttpResponse.json({ design });
    }),
  );
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><PublicStudiosTab /></QueryClientProvider>);
  return puts;
}
it("uses a compact accessible select and always confirms before PUT, then refreshes", async () => {
  const puts = setup();
  const select = await screen.findByRole("combobox", { name: "디자인" });
  expect(screen.getAllByRole("option")).toHaveLength(5);
  fireEvent.change(select, { target: { value: "vinyl" } });
  expect(screen.getByRole("dialog", { name: "바이닐 바로 바꿀까요?" }).textContent).toContain("안에 있는 사람은 모두 문 앞으로 옮겨져요.");
  expect(puts).toHaveLength(0);
  expect(document.activeElement?.textContent).toBe("취소");
  fireEvent.click(screen.getByRole("button", { name: "바꾸기" }));
  await waitFor(() => expect(select).toHaveProperty("value", "vinyl"));
  expect(puts).toEqual([{ design: "vinyl" }]);
  expect(screen.queryByRole("dialog")).toBeNull();
});
it.each([["STU-031", 429, "잠시 후에 다시 바꿀 수 있어요"], ["STU-030", 409, "요청을 처리하지 못했어요"]])("keeps %s inline", async (code, status, copy) => {
  setup();
  server.use(http.put("*/api/admin/studios/public/design", () => HttpResponse.json({ code }, { status: Number(status) })));
  fireEvent.change(await screen.findByRole("combobox", { name: "디자인" }), { target: { value: "live" } });
  fireEvent.click(screen.getByRole("button", { name: "바꾸기" }));
  expect((await screen.findByRole("alert")).textContent).toContain(copy);
});
it("flag off preserves the existing public-studio tools", async () => {
  flags.studioDesigns = false;
  setup();
  await screen.findByText("공개 작업실");
  expect(screen.queryByRole("combobox", { name: "디자인" })).toBeNull();
  expect(screen.queryByRole("img")).toBeNull();
});
