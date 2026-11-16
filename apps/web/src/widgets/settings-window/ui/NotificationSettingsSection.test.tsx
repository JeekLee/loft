// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { createNotificationMock } from "@/shared/api/mocks";
import { NotificationSettingsSection } from "./NotificationSettingsSection";
const flags = vi.hoisted(() => ({ features: { voice: true, perform: true, messages: true } }));
vi.mock("@/shared/config/features", () => flags);
const server = setupServer();
/** `GET|PUT /api/me/message-settings` (R10): `get` fails the load with that status; `put` may hold or replace the PUT answer. */
function messageSettings(initial: "EVERYONE" | "FRIENDS" | "NOBODY" = "EVERYONE", { put, get }: { put?: () => Promise<Response | undefined>; get?: number } = {}) {
  const state = { receive: initial, puts: [] as unknown[] };
  server.use(
    http.get("*/api/me/message-settings", () => get ? HttpResponse.json({ code: "COM-500" }, { status: get }) : HttpResponse.json({ receive: state.receive })),
    http.put("*/api/me/message-settings", async ({ request }) => {
      const body = await request.json() as { receive: typeof initial };
      state.puts.push(body);
      const answer = await put?.();
      if (answer) return answer;
      state.receive = body.receive;
      return HttpResponse.json({ receive: state.receive });
    }),
  );
  return state;
}
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); Object.assign(flags.features, { perform: true, messages: true }); });
afterAll(() => server.close());
const mount = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })}><NotificationSettingsSection /></QueryClientProvider>);

it("shows the friend perform switch on by default with its help text and saves a change", async () => {
  messageSettings();
  const mock = createNotificationMock();
  server.use(...mock.handlers);
  mount();
  const toggle = await screen.findByRole("switch", { name: "친구 작업실 공연 알림" });
  await waitFor(() => expect((toggle as HTMLInputElement).disabled).toBe(false));
  expect((toggle as HTMLInputElement).checked).toBe(true);
  expect(screen.getByText("친구가 자기 작업실에서 공연을 시작하면 알려요. 같은 친구는 30분에 한 번만 알려요.")).toBeTruthy();
  fireEvent.click(toggle);
  await waitFor(() => expect(mock.preferences().friendPerform).toBe(false));
  expect((toggle as HTMLInputElement).checked).toBe(false);
});

it("optimistically flips the switch then rolls back a failed PUT with an inline error", async () => {
  let release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  messageSettings();
  server.use(http.put("*/api/me/notification-preferences", async () => { await pending; return HttpResponse.json({ code: "COM-500" }, { status: 500 }); }), ...createNotificationMock().handlers);
  mount();
  const toggle = await screen.findByRole("switch");
  await waitFor(() => expect((toggle as HTMLInputElement).disabled).toBe(false));
  fireEvent.click(toggle);
  await waitFor(() => expect((toggle as HTMLInputElement).checked).toBe(false));
  release();
  expect((await screen.findByRole("alert")).textContent).toBe("알림 설정을 바꾸지 못했어요. 다시 시도해 주세요.");
  await waitFor(() => expect((toggle as HTMLInputElement).checked).toBe(true));
});

it("a failed load says it could not load, not that a change failed, and offers a retry", async () => {
  messageSettings();
  server.use(http.get("*/api/me/notification-preferences", () => HttpResponse.json({ code: "COM-500" }, { status: 500 })));
  mount();
  expect((await screen.findByRole("alert")).textContent).toBe("알림 설정을 불러오지 못했어요.");
  expect(screen.getByRole("button", { name: "다시 시도" })).toBeTruthy();
});

describe("쪽지 받기 (M22 R20b)", () => {
  const radios = () => screen.getAllByRole("radio") as HTMLInputElement[];
  it("is a radio group 모두 / 친구만 / 받지 않기 with its help text, 모두 by default, and saves a choice", async () => {
    server.use(...createNotificationMock().handlers);
    const state = messageSettings();
    mount();
    const group = await screen.findByRole("radiogroup", { name: "쪽지 받기" });
    expect(screen.getByText("누가 나에게 새 쪽지를 보낼 수 있는지 골라요. 차단한 사람은 언제나 못 보내요.")).toBeTruthy();
    await waitFor(() => expect(radios().map(radio => radio.disabled)).toEqual([false, false, false]));
    expect(radios().map(radio => [radio.labels?.[0]?.textContent, radio.checked])).toEqual([["모두", true], ["친구만", false], ["받지 않기", false]]);
    // Native radios sharing one name: the browser moves the choice with the arrow keys.
    expect(new Set(radios().map(radio => radio.name)).size).toBe(1);
    expect(group.contains(radios()[0]!)).toBe(true);
    fireEvent.click(screen.getByRole("radio", { name: "친구만" }));
    await waitFor(() => expect(state.receive).toBe("FRIENDS"));
    expect(state.puts).toEqual([{ receive: "FRIENDS" }]);
    expect((screen.getByRole("radio", { name: "친구만" }) as HTMLInputElement).checked).toBe(true);
  });

  it("shows the stored choice", async () => {
    server.use(...createNotificationMock().handlers);
    messageSettings("NOBODY");
    mount();
    await waitFor(() => expect((screen.getByRole("radio", { name: "받지 않기" }) as HTMLInputElement).checked).toBe(true));
  });

  it("optimistically moves the choice, then rolls back a failed PUT with its own inline error", async () => {
    server.use(...createNotificationMock().handlers);
    let release!: () => void;
    const pending = new Promise<void>(resolve => { release = resolve; });
    messageSettings("EVERYONE", { put: async () => { await pending; return HttpResponse.json({ code: "COM-500" }, { status: 500 }); } });
    mount();
    await waitFor(() => expect(radios()[0]!.disabled).toBe(false));
    fireEvent.click(screen.getByRole("radio", { name: "받지 않기" }));
    await waitFor(() => expect((screen.getByRole("radio", { name: "받지 않기" }) as HTMLInputElement).checked).toBe(true));
    release();
    expect((await screen.findByRole("alert")).textContent).toBe("쪽지 받기 설정을 바꾸지 못했어요. 다시 시도해 주세요.");
    await waitFor(() => expect((screen.getByRole("radio", { name: "모두" }) as HTMLInputElement).checked).toBe(true));
  });

  it("a failed load says so and offers a retry", async () => {
    server.use(...createNotificationMock().handlers);
    messageSettings("EVERYONE", { get: 500 });
    mount();
    expect((await screen.findByRole("alert")).textContent).toBe("쪽지 받기 설정을 불러오지 못했어요.");
    expect(screen.getByRole("button", { name: "다시 시도" })).toBeTruthy();
  });

  it.each([
    [true, true, true, true],
    [true, false, true, false],
    [false, true, false, true],
  ])("perform %s × messages %s: perform switch %s, 쪽지 받기 %s", async (perform, messages, showsSwitch, showsRadios) => {
    Object.assign(flags.features, { perform, messages });
    server.use(...createNotificationMock().handlers);
    messageSettings();
    mount();
    await waitFor(() => expect(screen.queryAllByRole("switch").length + screen.queryAllByRole("radiogroup").length).toBeGreaterThan(0));
    expect(screen.queryByRole("switch", { name: "친구 작업실 공연 알림" }) !== null).toBe(showsSwitch);
    expect(screen.queryByRole("radiogroup", { name: "쪽지 받기" }) !== null).toBe(showsRadios);
  });
});
