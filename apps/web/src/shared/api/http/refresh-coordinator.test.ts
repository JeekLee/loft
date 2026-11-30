import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createRefreshCoordinator, RefreshRecoveryError, type RefreshChannel, type RefreshDependencies, type RefreshMessage } from "./refresh-coordinator";
const failure = (code = "SEC-903", status = 401, marker = true) => new Response(JSON.stringify({ code }), {
  status, headers: marker ? { "X-Loft-Auth-Failure": "pre-controller" } : {},
});
const delayForTest = (ms: number) => new Promise<void>(resolve => setTimeout(resolve, ms));
const ok = () => new Response(null, { status: 204 });
function dependencies(overrides: Partial<RefreshDependencies> = {}): RefreshDependencies {
  return { refresh: vi.fn(async () => ok()), now: () => Date.now(), random: () => 0,
    onLogout: vi.fn(), locks: { request: async (_, _options, callback) => callback() }, ...overrides };
}
function bus() {
  const listeners = new Set<(message: RefreshMessage) => void>();
  return (): RefreshChannel => {
    let own: ((message: RefreshMessage) => void) | undefined;
    return { postMessage(message) { for (const listener of listeners) if (listener !== own) listener(message); },
      subscribe(listener) { own = listener; listeners.add(listener); return () => { listeners.delete(listener); }; } };
  };
}
describe("dormant refresh coordinator", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());
  it("uses a cheap probe instead of a three-second multipart probe and replays once outside the lock", async () => {
    let held = false;
    const deps = dependencies({ probe: vi.fn(async () => failure()), locks: { request: async (_n, _o, callback) => { held = true; try { return await callback(); } finally { held = false; } } } });
    const send = vi.fn((signal?: AbortSignal) => new Promise<Response>((resolve, reject) => {
      expect(held).toBe(false);
      const timer = setTimeout(() => resolve(ok()), 3000);
      signal?.addEventListener("abort", () => { clearTimeout(timer); reject(new DOMException("aborted", "AbortError")); });
    }));
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/uploads", body: new FormData(), replayable: true, send }, failure());
    await vi.runAllTimersAsync(); expect((await pending).ok).toBe(true);
    expect(deps.probe).toHaveBeenCalledTimes(1); expect(deps.refresh).toHaveBeenCalledTimes(1); expect(send).toHaveBeenCalledTimes(1);
  });

  it("maps its own synchronous abort rejection to retryable unavailable", async () => {
    const deps = dependencies({ probe: signal => new Promise((_resolve, reject) => signal.addEventListener("abort", () => reject(new DOMException("aborted", "AbortError")))) });
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/uploads", body: new Blob(["file"]), send: vi.fn(async () => ok()) }, failure());
    const rejected = expect(pending).rejects.toMatchObject({ reason: "unavailable" });
    await vi.advanceTimersByTimeAsync(2000); await rejected;
    expect(deps.refresh).not.toHaveBeenCalled();
  });

  it("uses server-relative expiry even when the browser clock is far behind", async () => {
    const serverNow = Date.now() + 3600000;
    const deps = dependencies({ probe: async () => new Response(null, { status: 200, headers: { Date: new Date(serverNow).toUTCString(), "X-Loft-Access-Expires-At": new Date(serverNow - 1).toISOString() } }) });
    await createRefreshCoordinator(deps).renew(); expect(deps.refresh).toHaveBeenCalledTimes(1);
  });

  it("aborts timed-out probes and releases the lock within its wait budget", async () => {
    let captured: AbortSignal | undefined; let held = false;
    const deps = dependencies({ locks: { request: async (_name, _options, callback) => { held = true; try { return await callback(); } finally { held = false; } } } });
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/a", send: signal => { captured = signal; return new Promise(() => {}); } }, failure());
    const rejected = expect(pending).rejects.toMatchObject({ reason: "unavailable" });
    await vi.advanceTimersByTimeAsync(2499); await rejected;
    expect(captured?.aborted).toBe(true); expect(held).toBe(false);
  });

  it("a slow final replay runs outside the lock and keeps its caller-controlled lifetime", async () => {
    let held = false; let sends = 0;
    const deps = dependencies({ locks: { request: async (_name, _options, callback) => { held = true; try { return await callback(); } finally { held = false; } } } });
    const send = vi.fn(async () => { if (++sends === 1) return failure(); expect(held).toBe(false); await delayForTest(5000); return ok(); });
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/a", send }, failure());
    await vi.runAllTimersAsync(); expect((await pending).status).toBe(204);
  });

  it("twelve renewing tabs probe shared fresh cookies and rotate only once without a channel", async () => {
    let tail = Promise.resolve(); let fresh = false; const refresh = vi.fn(async () => { fresh = true; return ok(); });
    const locks: NonNullable<RefreshDependencies["locks"]> = { request: (_name, _options, callback) => {
      const work = tail.then(callback); tail = work.then(() => {}, () => {}); return work;
    } };
    const probe = vi.fn(async () => new Response(null, { status: 200, headers: { Date: new Date().toUTCString(), "X-Loft-Access-Expires-At": new Date(Date.now() + (fresh ? 900000 : -1)).toISOString() } }));
    const tabs = Array.from({ length: 12 }, () => createRefreshCoordinator(dependencies({ locks, refresh, probe })));
    await Promise.all(tabs.map(tab => tab.renew())); expect(refresh).toHaveBeenCalledTimes(1); expect(probe).toHaveBeenCalledTimes(12);
  });

  it("failed logout neither invalidates pending auth nor broadcasts; successful logout waits for the refresh lock", async () => {
    let held = false; const posts: unknown[] = [];
    const deps = dependencies({ locks: { request: async (_name, _options, callback) => { held = true; try { return await callback(); } finally { held = false; } } },
      channel: { subscribe: () => () => {}, postMessage: value => posts.push(value) } });
    const tab = createRefreshCoordinator(deps); const generation = tab.generation();
    const failed = await tab.logoutRequest(async () => { expect(held).toBe(true); return new Response(null, { status: 503 }); });
    expect(failed.status).toBe(503); expect(tab.generation()).toBe(generation); expect(posts).toEqual([]);
    await tab.logoutRequest(async () => { expect(held).toBe(true); return new Response(null, { status: 401 }); });
    expect(tab.generation()).toBe(generation + 1); expect(posts).toEqual([{ type: "logout" }]);
  });

  it("shares socket renewal with pending HTTP recovery and fences logout", async () => {
    let finish: ((response: Response) => void) | undefined;
    const deps = dependencies({ refresh: vi.fn(() => new Promise<Response>((resolve) => { finish = resolve; })) });
    const coordinator = createRefreshCoordinator(deps);
    const renewal = coordinator.renew();
    const send = vi.fn(async () => ok());
    const recovering = coordinator.recover({ path: "/api/me", send }, failure());
    const rejectedRenewal = expect(renewal).rejects.toMatchObject({ reason: "logged-out" });
    const rejectedRecovery = expect(recovering).rejects.toMatchObject({ reason: "logged-out" });
    await vi.advanceTimersByTimeAsync(0);
    coordinator.logout();
    finish?.(ok());
    await rejectedRenewal;
    await rejectedRecovery;
    expect(deps.refresh).toHaveBeenCalledTimes(1);
    expect(send).not.toHaveBeenCalled();
  });
  it("bounds a stuck replay while holding the cross-tab lock", async () => {
    const deps = dependencies();
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/me", send: () => new Promise<Response>(() => {}) }, failure());
    const rejected = expect(pending).rejects.toMatchObject({ reason: "unavailable" });
    await vi.runAllTimersAsync();
    await rejected;
    expect(deps.onLogout).not.toHaveBeenCalled();
  });
  it.each(["SEC-902", "SEC-907", "SEC-908", "SEC-909", "COM-401", "IDN-901"])("refuses %s", async (code) => {
    const deps = dependencies(); const send = vi.fn(); const response = failure(code);
    expect(await createRefreshCoordinator(deps).recover({ path: "/api/me", send }, response)).toBe(response);
    expect(send).not.toHaveBeenCalled(); expect(deps.refresh).not.toHaveBeenCalled();
  });
  it.each([403, 409, 500, 503, 200])("refuses status %s", async (status) => {
    const deps = dependencies(); const response = failure("SEC-903", status);
    expect(await createRefreshCoordinator(deps).recover({ path: "/api/me", send: vi.fn() }, response)).toBe(response);
    expect(deps.refresh).not.toHaveBeenCalled();
  });
  it("requires the pre-controller marker", async () => {
    const deps = dependencies(); const response = failure("SEC-903", 401, false);
    expect(await createRefreshCoordinator(deps).recover({ path: "/api/me", send: vi.fn() }, response)).toBe(response);
    expect(deps.refresh).not.toHaveBeenCalled();
  });
  it.each(["/api/auth/refresh", "/api/logout", "/api/auth/csrf", "/oauth2/authorization/google", "/login/oauth2/code/google?code=ignored"])("never recurses for %s", async (path) => {
    const deps = dependencies(); const send = vi.fn(); const response = failure();
    expect(await createRefreshCoordinator(deps).recover({ path, send }, response)).toBe(response);
    expect(send).not.toHaveBeenCalled();
  });
  it("coalesces same-tab requests and replays each successful controller exactly once", async () => {
    let fresh = false;
    const deps = dependencies({ refresh: vi.fn(async () => { await new Promise((resolve) => setTimeout(resolve, 10)); fresh = true; return ok(); }) });
    const send = vi.fn(async () => fresh ? ok() : failure());
    const coordinator = createRefreshCoordinator(deps);
    const first = coordinator.recover({ path: "/api/a", body: "{}", contentType: "application/json", send }, failure());
    const second = coordinator.recover({ path: "/api/b", body: new Blob(["binary"]), send }, failure());
    await vi.runAllTimersAsync();
    expect((await first).status).toBe(204); expect((await second).status).toBe(204);
    expect(deps.refresh).toHaveBeenCalledTimes(1); expect(send).toHaveBeenCalledTimes(2);
  });
  it("serializes two tabs with Web Locks and rechecks shared cookies", async () => {
    let tail = Promise.resolve(); let fresh = false;
    const names: string[] = [];
    const locks: NonNullable<RefreshDependencies["locks"]> = { request<T>(name: string, _options: { signal: AbortSignal }, callback: () => Promise<T>): Promise<T> {
      names.push(name); const result = tail.then(callback); tail = result.then(() => undefined); return result;
    } };
    const refresh = vi.fn(async () => { fresh = true; return ok(); });
    const a = createRefreshCoordinator(dependencies({ locks, refresh }));
    const b = createRefreshCoordinator(dependencies({ locks, refresh }));
    const send = vi.fn(async () => fresh ? ok() : failure());
    const responses = await Promise.all([a.recover({ path: "/api/a", send }, failure()), b.recover({ path: "/api/b", send }, failure())]);
    expect(responses.map((response) => response.status)).toEqual([204, 204]);
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(names).toEqual(["loft-auth-refresh", "loft-auth-refresh"]);
  });
  it("coordinates two tabs with BroadcastChannel and jitter without Web Locks", async () => {
    const channel = bus(); let fresh = false;
    const refresh = vi.fn(async () => { fresh = true; return ok(); });
    const a = createRefreshCoordinator(dependencies({ locks: undefined, channel: channel(), refresh }));
    const b = createRefreshCoordinator(dependencies({ locks: undefined, channel: channel(), refresh, random: () => 1 }));
    const send = async () => fresh ? ok() : failure();
    const results = Promise.all([a.recover({ path: "/api/a", send }, failure()), b.recover({ path: "/api/b", send }, failure())]);
    await vi.runAllTimersAsync(); expect((await results).map((response) => response.status)).toEqual([204, 204]);
    expect(refresh).toHaveBeenCalledTimes(1); a.dispose(); b.dispose();
  });
  it("bounds 409 retry even without either browser primitive", async () => {
    const deps = dependencies({ locks: undefined, refresh: vi.fn(async () => failure("IDN-903", 409)) });
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/a", send: async () => failure() }, failure());
    const assertion = expect(pending).rejects.toMatchObject({ reason: "retry-manually" });
    await vi.runAllTimersAsync(); await assertion; expect(deps.refresh).toHaveBeenCalledTimes(2);
  });
  it("does not retry a race past the three-second bearer grace", async () => {
    let now = 0;
    const deps = dependencies({ now: () => now, refresh: vi.fn(async () => { now = 3000; return failure("IDN-903", 409); }) });
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/a", send: async () => failure() }, failure());
    const assertion = expect(pending).rejects.toMatchObject({ reason: "retry-manually" });
    await vi.runAllTimersAsync(); await assertion; expect(deps.refresh).toHaveBeenCalledTimes(1);
  });
  it("uses cookies applied during 409 without another refresh", async () => {
    let fresh = false;
    const deps = dependencies({ refresh: vi.fn(async () => { fresh = true; return failure("IDN-903", 409); }) });
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/a", send: async () => fresh ? ok() : failure() }, failure());
    await vi.runAllTimersAsync(); expect((await pending).status).toBe(204); expect(deps.refresh).toHaveBeenCalledTimes(1);
  });
  it.each(["503", "timeout", "network"])("preserves login on %s", async (kind) => {
    const deps = dependencies({ refresh: vi.fn(async () => {
      if (kind === "network") throw new TypeError("network");
      if (kind === "timeout") return new Promise<Response>(() => {});
      return failure("IDN-905", 503);
    }) });
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/a", send: async () => failure() }, failure());
    const assertion = expect(pending).rejects.toMatchObject({ reason: "unavailable" });
    await vi.runAllTimersAsync(); await assertion; expect(deps.onLogout).not.toHaveBeenCalled();
  });
  it("fences late refresh results after cross-tab logout", async () => {
    const channel = bus(); let finish: ((response: Response) => void) | undefined;
    const deps = dependencies({ channel: channel(), refresh: () => new Promise((resolve) => { finish = resolve; }) });
    const a = createRefreshCoordinator(deps); const b = createRefreshCoordinator(dependencies({ channel: channel() }));
    const send = vi.fn(async () => failure());
    const pending = a.recover({ path: "/api/a", send }, failure());
    const assertion = expect(pending).rejects.toMatchObject({ reason: "logged-out" });
    await vi.advanceTimersByTimeAsync(0); b.logout(); finish?.(ok()); await assertion;
    expect(send).toHaveBeenCalledTimes(1); expect(deps.onLogout).toHaveBeenCalledTimes(1);
  });
  it("refuses streaming and non-JSON bodies without probing", async () => {
    for (const body of [new ReadableStream(), new FormData(), "not json"]) {
      const deps = dependencies(); const send = vi.fn();
      await expect(createRefreshCoordinator(deps).recover({ path: "/api/a", body, send }, failure())).rejects.toBeInstanceOf(RefreshRecoveryError);
      expect(send).not.toHaveBeenCalled(); expect(deps.refresh).not.toHaveBeenCalled();
    }
  });
  it("does not recursively recover a second 401 after refresh", async () => {
    const deps = dependencies(); const send = vi.fn(async () => failure());
    expect((await createRefreshCoordinator(deps).recover({ path: "/api/a", send }, failure())).status).toBe(401);
    expect(deps.refresh).toHaveBeenCalledTimes(1); expect(send).toHaveBeenCalledTimes(2);
  });
  it("fences logout while the initial failure body is still being checked", async () => {
    const deps = dependencies(); const coordinator = createRefreshCoordinator(deps); const send = vi.fn();
    const pending = coordinator.recover({ path: "/api/a", send }, failure());
    coordinator.logout();
    await expect(pending).rejects.toMatchObject({ reason: "logged-out" });
    expect(send).not.toHaveBeenCalled(); expect(deps.refresh).not.toHaveBeenCalled();
  });
  it("bounds a stuck Web Lock without logging out or executing a late queued callback", async () => {
    let queued: (() => Promise<unknown>) | undefined;
    const deps = dependencies({ locks: { request: (_name, _options, callback) => {
      queued = callback;
      return new Promise(() => {});
    } } });
    const send = vi.fn();
    const pending = createRefreshCoordinator(deps).recover({ path: "/api/a", send }, failure());
    const assertion = expect(pending).rejects.toMatchObject({ reason: "unavailable" });
    await vi.runAllTimersAsync(); await assertion;
    await expect(queued?.()).rejects.toMatchObject({ reason: "unavailable" });
    expect(send).not.toHaveBeenCalled(); expect(deps.onLogout).not.toHaveBeenCalled();
  });
  it("logs out on a definitive refresh 401 and broadcasts only fixed status", async () => {
    const channel = { postMessage: vi.fn(), subscribe: () => () => {} };
    const deps = dependencies({ channel, refresh: async () => failure("IDN-904") });
    await expect(createRefreshCoordinator(deps).recover({ path: "/api/a", send: async () => failure() }, failure())).rejects.toMatchObject({ reason: "logged-out" });
    expect(deps.onLogout).toHaveBeenCalledOnce();
    expect(channel.postMessage).toHaveBeenCalledExactlyOnceWith({ type: "logout" });
  });

});
