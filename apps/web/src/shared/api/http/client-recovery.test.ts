// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from "vitest";

let posts: unknown[];
let client: typeof import("./client");
beforeEach(async () => {
  vi.resetModules(); posts = [];
  vi.stubGlobal("BroadcastChannel", class {
    postMessage(message: unknown) { posts.push(message); }
    addEventListener() {} removeEventListener() {} close() {}
  });
  document.cookie = "XSRF-TOKEN=first; path=/";
  client = await import("./client");
});
afterEach(() => { client.authCoordinator().dispose(); vi.unstubAllGlobals(); });
const expired = () => new Response(JSON.stringify({ code: "SEC-903" }), { status: 401, headers: { "X-Loft-Auth-Failure": "pre-controller" } });

it("real HTTP wiring probes, refreshes, rereads CSRF and replays once before onResponse", async () => {
  let fresh = false; let mutations = 0; const csrf: string[] = [];
  const fetcher = vi.fn(async (url: URL, init?: RequestInit) => {
    if (url.pathname === "/api/auth/refresh") { fresh = true; document.cookie = "XSRF-TOKEN=rotated; path=/"; return new Response(null, { status: 204 }); }
    csrf.push(new Headers(init?.headers).get("X-XSRF-TOKEN") ?? "");
    if (!fresh) return expired();
    mutations++; return new Response(JSON.stringify({ done: true }), { headers: { "X-Result": "final" } });
  });
  vi.stubGlobal("fetch", fetcher);
  const onResponse = vi.fn();
  await expect(client.http.post("/api/things", { value: 1 }, { onResponse })).resolves.toEqual({ done: true });
  expect(fetcher).toHaveBeenCalledTimes(4); expect(mutations).toBe(1);
  expect(csrf).toEqual(["first", "first", "rotated"]);
  expect(onResponse).toHaveBeenCalledTimes(1);
  expect(onResponse.mock.calls[0]?.[0].headers.get("X-Result")).toBe("final");
  expect(posts).toContainEqual({ type: "refreshed" });
});

it.each([204, 401])("logout %s broadcasts through the real client and clears local auth", async status => {
  vi.stubGlobal("fetch", vi.fn(async () => new Response(status === 401 ? JSON.stringify({ code: "IDN-901" }) : null, { status })));
  const event = vi.fn(); window.addEventListener("loft-auth-logout", event);
  try {
    await client.http.post("/api/logout").catch(() => {});
    expect(posts).toEqual([{ type: "logout" }]); expect(event).toHaveBeenCalledTimes(1);
  } finally { window.removeEventListener("loft-auth-logout", event); }
});

it("a failed logout preserves auth generation and does not broadcast", async () => {
  vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify({ code: "IDN-905" }), { status: 503 })));
  const generation = client.authCoordinator().generation();
  await expect(client.http.post("/api/logout")).rejects.toMatchObject({ status: 503 });
  expect(client.authCoordinator().generation()).toBe(generation); expect(posts).toEqual([]);
});
