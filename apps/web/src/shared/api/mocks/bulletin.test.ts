// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { http as client, type components } from "@/shared/api/http";
import { createBulletinMock } from "./bulletin";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());
it("member notices show unread until seen, including refetch after acknowledgement", async () => {
  const mock = createBulletinMock(); server.use(...mock.handlers);
  const list = () => client.get<components["schemas"]["NoticeList"]>("/api/notices");
  expect((await list()).unread).toBe(true);
  await client.post("/api/notices/seen");
  const seen = await list(); expect(seen.unread).toBe(false); expect(seen.notices.length).toBeGreaterThan(0);
  expect(mock.calls).toEqual(["list", "seen", "list"]);
});
