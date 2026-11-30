/** Bounded cookie recovery shared by HTTP, uploads and socket renewal. */
export type RefreshMessage = { type: "refreshed" | "logout" };
export type RefreshChannel = {
  postMessage(message: RefreshMessage): void;
  subscribe(listener: (message: RefreshMessage) => void): () => void;
};
export type RefreshDependencies = {
  refresh(signal: AbortSignal): Promise<Response>;
  probe?(signal: AbortSignal): Promise<Response>;
  now(): number;
  random(): number;
  locks?: { request<T>(name: string, options: { signal: AbortSignal }, callback: () => Promise<T>): Promise<T> };
  channel?: RefreshChannel;
  onLogout(): void;
  timeoutMs?: number;
  lockWaitMs?: number;
};
export type RecoverableRequest = {
  path: string;
  /** Serialized JSON, an immutable reusable Blob, or no body. Other BodyInit forms are refused. */
  body?: BodyInit | null;
  contentType?: string;
  /** Rebuild headers (especially CSRF) each time. Never route this through recovery recursively. */
  send(signal?: AbortSignal): Promise<Response>;
  /** Only buffered multipart snapshots may opt in; streams remain forbidden. */
  replayable?: boolean;
};
export class RefreshRecoveryError extends Error {
  constructor(readonly reason: "retry-manually" | "unavailable" | "logged-out" | "stream-body") {
    super(reason);
  }
}
const EXCLUDED = new Set(["/api/auth/refresh", "/api/logout", "/api/auth/csrf",
  "/oauth2/authorization/google", "/login/oauth2/code/google"]);

export async function isRefreshableFailure(response: Response): Promise<boolean> {
  if (response.status !== 401 || response.headers.get("X-Loft-Auth-Failure") !== "pre-controller") return false;
  try {
    const body = await response.clone().json() as { code?: unknown };
    return body.code === "SEC-901" || body.code === "SEC-903";
  } catch { return false; }
}

function reusable(request: RecoverableRequest): boolean {
  if (request.replayable && request.body instanceof FormData) return true;
  if (request.body == null || request.body instanceof Blob) return true;
  if (typeof request.body !== "string" || request.contentType?.split(";")[0]?.trim() !== "application/json") return false;
  try { JSON.parse(request.body); return true; } catch { return false; }
}
const delay = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

export function createRefreshCoordinator(deps: RefreshDependencies) {
  let generation = 0;
  let refreshed = 0;
  let flight: Promise<void> | undefined;
  const unsubscribe = deps.channel?.subscribe((message) => {
    if (message.type === "logout") { generation++; deps.onLogout(); }
    else if (message.type === "refreshed") refreshed++;
  });
  function assertGeneration(expected: number) {
    if (expected !== generation) throw new RefreshRecoveryError("logged-out");
  }
  async function refresh(expected: number, scope?: AbortSignal): Promise<Response> {
    assertGeneration(expected);
    if (scope?.aborted) throw new RefreshRecoveryError("unavailable");
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout> | undefined;
    try {
      return await Promise.race([
        deps.refresh(scope ? AbortSignal.any([scope, controller.signal]) : controller.signal),
        new Promise<never>((_, reject) => {
          timer = setTimeout(() => { controller.abort(); reject(new RefreshRecoveryError("unavailable")); }, deps.timeoutMs ?? 2000);
        }),
      ]);
    } catch { assertGeneration(expected); throw new RefreshRecoveryError("unavailable"); }
    finally { clearTimeout(timer); }
  }
  async function send(request: RecoverableRequest, scope?: AbortSignal): Promise<Response> {
    if (scope?.aborted) throw new RefreshRecoveryError("unavailable");
    const controller = new AbortController();
    const signal = scope ? AbortSignal.any([scope, controller.signal]) : controller.signal;
    let timer: ReturnType<typeof setTimeout> | undefined;
    try { return await Promise.race([request.send(signal), new Promise<never>((_, reject) => {
      timer = setTimeout(() => { controller.abort(); reject(new RefreshRecoveryError("unavailable")); }, deps.timeoutMs ?? 2000);
    })]); } catch (error) { if (signal.aborted) throw new RefreshRecoveryError("unavailable"); throw error; } finally { clearTimeout(timer); }
  }
  async function hold(work: (signal: AbortSignal) => Promise<void>) {
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout> | undefined;
    try { await Promise.race([work(controller.signal), new Promise<never>((_, reject) => {
      timer = setTimeout(() => { controller.abort(); reject(new RefreshRecoveryError("unavailable")); }, Math.max(1, (deps.lockWaitMs ?? 2500) - 1));
    })]); } catch (error) { if (controller.signal.aborted) throw new RefreshRecoveryError("unavailable"); throw error; } finally { clearTimeout(timer); }
  }
  async function recover(request: RecoverableRequest, failed: Response): Promise<Response> {
    const expected = generation;
    const path = request.path.split(/[?#]/u)[0] ?? "";
    if (!path.startsWith("/api/") || EXCLUDED.has(path.replace(/\/$/u, "")) || !await isRefreshableFailure(failed)) return failed;
    if (!reusable(request)) throw new RefreshRecoveryError("stream-body");
    assertGeneration(expected);
    if (flight) {
      await flight;
      assertGeneration(expected);
      const result = await request.send();
      assertGeneration(expected);
      return result;
    }
    let response: Response | undefined;
    let replay = false;
    const seen = refreshed;
    const work = async (scope?: AbortSignal) => {
      assertGeneration(expected);
      // A safe pre-controller refusal proves the controller did not run. If this check
      // succeeds, it IS the one replay: return it, never execute the controller twice.
      const bodyProbe = request.body != null;
      if (bodyProbe) {
        // Never upload a body under the cross-tab lock: nginx may buffer it before authentication.
        if (deps.probe) {
          const probe = await send({ path: "/api/me", send: signal => deps.probe!(signal!) }, scope);
          assertGeneration(expected);
          if (probe.ok) { replay = true; return; }
          if (probe.status !== 401) throw new RefreshRecoveryError("unavailable");
        }
      } else {
        response = await send(request, scope);
        assertGeneration(expected);
        if (!await isRefreshableFailure(response)) return;
      }
      const deadline = deps.now() + 2500;
      for (let attempt = 0; attempt < 2; attempt++) {
        if (attempt > 0 && deps.now() >= deadline) throw new RefreshRecoveryError("retry-manually");
        const result = await refresh(expected, scope);
        assertGeneration(expected);
        if (result.status === 204) {
          refreshed++;
          deps.channel?.postMessage({ type: "refreshed" });
          replay = true;
          return;
        }
        if (result.status === 409) {
          if (attempt === 1) throw new RefreshRecoveryError("retry-manually");
          await delay(100 + deps.random() * 100);
          assertGeneration(expected);
          if (bodyProbe) {
            if (deps.probe) {
              const probe = await send({ path: "/api/me", send: signal => deps.probe!(signal!) }, scope);
              assertGeneration(expected);
              if (probe.ok) { replay = true; return; }
              if (probe.status !== 401) throw new RefreshRecoveryError("unavailable");
            }
          } else {
            response = await send(request, scope);
            assertGeneration(expected);
            if (!await isRefreshableFailure(response)) return;
          }
          continue;
        }
        if (result.status === 401) {
          generation++;
          deps.channel?.postMessage({ type: "logout" });
          deps.onLogout();
          throw new RefreshRecoveryError("logged-out");
        }
        throw new RefreshRecoveryError("unavailable");
      }
    };
    const coordinated = async () => {
      if (deps.locks) {
        const controller = new AbortController();
        let waiting = true;
        let timer: ReturnType<typeof setTimeout> | undefined;
        try {
          await Promise.race([
            deps.locks.request("loft-auth-refresh", { signal: controller.signal }, async () => {
              // Also guard injected implementations that ignore cancellation.
              if (!waiting) throw new RefreshRecoveryError("unavailable");
              waiting = false;
              clearTimeout(timer);
              await hold(work);
            }),
            new Promise<never>((_, reject) => {
              if (!waiting) return;
              timer = setTimeout(() => {
                waiting = false;
                controller.abort();
                reject(new RefreshRecoveryError("unavailable"));
              }, deps.lockWaitMs ?? 2500);
            }),
          ]);
          return;
        } catch (error) {
          assertGeneration(expected);
          if (error instanceof RefreshRecoveryError) throw error;
          throw new RefreshRecoveryError("unavailable");
        } finally { clearTimeout(timer); }
      }
      // BroadcastChannel success received during jitter means the probe will use the
      // newly shared cookies. No bearer or family identifiers enter tab messages.
      await delay(100 + deps.random() * 150);
      assertGeneration(expected);
      if (refreshed !== seen && request.body == null) {
        response = await send(request);
        assertGeneration(expected);
        if (!await isRefreshableFailure(response)) return;
      }
      await work();
    };
    flight = coordinated();
    try { await flight; assertGeneration(expected); if (replay) { response = await request.send(); assertGeneration(expected); } return response ?? failed; }
    finally { flight = undefined; }
  }
  async function renew(): Promise<void> {
    const expected = generation;
    if (flight) { await flight; assertGeneration(expected); return; }
    const work = async (scope?: AbortSignal) => {
      if (deps.probe) {
        const probe = await send({ path: "/api/me", send: signal => deps.probe!(signal ?? new AbortController().signal) }, scope);
        assertGeneration(expected);
        if (probe.ok && Date.parse(probe.headers.get("X-Loft-Access-Expires-At") ?? "") - Date.parse(probe.headers.get("Date") ?? "") > 1000) return;
        if (!probe.ok && probe.status !== 401) throw new RefreshRecoveryError("unavailable");
      }
      const deadline = deps.now() + 2500;
      for (let attempt = 0; attempt < 2; attempt++) {
        assertGeneration(expected);
        if (attempt > 0 && deps.now() >= deadline) throw new RefreshRecoveryError("retry-manually");
        const result = await refresh(expected, scope);
        assertGeneration(expected);
        if (result.status === 204) {
          refreshed++;
          deps.channel?.postMessage({ type: "refreshed" });
          return;
        }
        if (result.status === 409 && attempt === 0) {
          await delay(100 + deps.random() * 100);
          continue;
        }
        if (result.status === 401) {
          generation++;
          deps.channel?.postMessage({ type: "logout" });
          deps.onLogout();
          throw new RefreshRecoveryError("logged-out");
        }
        throw new RefreshRecoveryError(result.status === 409 ? "retry-manually" : "unavailable");
      }
    };
    const run = async () => {
      if (!deps.locks) { await work(); return; }
      const controller = new AbortController();
      let started = false;
      const timer = setTimeout(() => controller.abort(), deps.lockWaitMs ?? 2500);
      try {
        await deps.locks.request("loft-auth-refresh", { signal: controller.signal }, async () => {
          if (controller.signal.aborted) throw new RefreshRecoveryError("unavailable");
          started = true;
          clearTimeout(timer);
          await hold(work);
        });
      } catch (error) {
        assertGeneration(expected);
        if (started && error instanceof RefreshRecoveryError) throw error;
        throw new RefreshRecoveryError("unavailable");
      } finally { clearTimeout(timer); }
    };
    flight = run();
    try { await flight; assertGeneration(expected); } finally { flight = undefined; }
  }
  async function logoutRequest(sendLogout: (signal?: AbortSignal) => Promise<Response>): Promise<Response> {
    if (flight) { try { await flight; } catch { /* A failed refresh does not suppress logout. */ } }
    let response: Response | undefined;
    const work = async (signal?: AbortSignal) => {
      response = await send({ path: "/api/logout", send: sendLogout }, signal);
      if (response.status === 409) {
        await delay(100);
        response = await send({ path: "/api/logout", send: sendLogout }, signal);
      }
      if (response.ok || response.status === 401) logout();
    };
    if (deps.locks) {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), deps.lockWaitMs ?? 2500);
      try { await deps.locks.request("loft-auth-refresh", { signal: controller.signal }, async () => {
        if (controller.signal.aborted) throw new RefreshRecoveryError("unavailable");
        clearTimeout(timer); await hold(work);
      }); } finally { clearTimeout(timer); }
    } else await work();
    if (!response) throw new RefreshRecoveryError("unavailable");
    return response;
  }
  function logout() { generation++; deps.channel?.postMessage({ type: "logout" }); deps.onLogout(); }
  return {
    recover,
    renew,
    logoutRequest,
    logout,
    dispose() { generation++; unsubscribe?.(); },
    generation: () => generation,
  };
}

/** Construct only when cutover is activated; importing this module creates no channels. */
export function browserRefreshChannel(): RefreshChannel | undefined {
  if (typeof BroadcastChannel === "undefined") return undefined;
  const channel = new BroadcastChannel("loft-auth");
  return {
    postMessage: (message) => channel.postMessage(message),
    subscribe(listener) {
      const receive = (event: MessageEvent<unknown>) => {
        const data = event.data as Partial<RefreshMessage> | null;
        if (data?.type === "refreshed" || data?.type === "logout") listener({ type: data.type });
      };
      channel.addEventListener("message", receive);
      return () => { channel.removeEventListener("message", receive); channel.close(); };
    },
  };
}
