// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, beforeAll, expect, it } from "vitest";
import { createMessageSettingsMock } from "./message";

const mock = createMessageSettingsMock();
const server = setupServer(...mock.handlers);
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterAll(() => server.close());
const url = (path: string) => new URL(path, location.origin).toString();

it("answers EVERYONE by default, stores a valid choice and refuses a bad one", async () => {
  expect(await (await fetch(url("/api/me/message-settings"))).json()).toEqual({ receive: "EVERYONE" });
  const put = (receive: unknown) => fetch(url("/api/me/message-settings"), { method: "PUT", headers: { "content-type": "application/json" }, body: JSON.stringify({ receive }) });
  expect(await (await put("FRIENDS")).json()).toEqual({ receive: "FRIENDS" });
  expect((await put("SOMEONE")).status).toBe(400);
  expect(mock.receive()).toBe("FRIENDS");
});
