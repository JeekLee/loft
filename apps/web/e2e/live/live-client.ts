import { ClientMessageSchema, create, Facing, fromBinary, type ServerMessage, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect } from "@playwright/test";

import { createRefreshCoordinator } from "../../src/shared/api/http/refresh-coordinator";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };

import { E2E_ADMIN_EMAIL } from "./admin-email";
import { uniqueEmail } from "./dev-login";

// Node-side clients of the live server (M4 S8): HTTP sessions (dev login + double-submit CSRF) for the admin and
// for extra applicants, and bot sockets for the people a scenario only needs as wire endpoints (capacity 8).
// They talk to the server directly (same ports as playwright.live.config.ts), never through a browser.

const serverPort = Number(process.env.LOFT_E2E_SERVER_PORT ?? 18080);
const webPort = Number(process.env.LOFT_E2E_WEB_PORT ?? 15173);
const backendURL = `http://127.0.0.1:${serverPort}`;
/** The only cross-origin WebSocket Origin the live server accepts (LOFT_WS_ALLOWED_ORIGINS = the Vite page). */
const pageOrigin = `http://localhost:${webPort}`;

export class ApiSession {
  private readonly cookies = new Map<string, string>();
  private readonly coordinator = createRefreshCoordinator({
    refresh: signal => this.rawCall("POST", "/api/auth/refresh", undefined, signal),
    now: Date.now, random: Math.random, onLogout: () => {},
  });

  private take(response: Response) {
    for (const header of response.headers.getSetCookie()) {
      const [pair] = header.split(";");
      const at = pair?.indexOf("=") ?? -1;
      if (pair && at > 0) {
        const name = pair.slice(0, at);
        const maxAge = /;\s*max-age=(-?\d+)/i.exec(header)?.[1];
        const expires = /;\s*expires=([^;]+)/i.exec(header)?.[1];
        if ((maxAge !== undefined && Number(maxAge) <= 0) ||
            (maxAge === undefined && expires !== undefined && Date.parse(expires) <= Date.now())) this.cookies.delete(name);
        else this.cookies.set(name, pair.slice(at + 1));
      }
    }
  }

  cookieHeader() {
    return [...this.cookies].map(([k, v]) => `${k}=${v}`).join("; ");
  }

  async call(method: string, path: string, body?: unknown): Promise<Response> {
    const send = (signal?: AbortSignal) => this.rawCall(method, path, body, signal);
    return this.coordinator.recover({path, body: body === undefined ? undefined : JSON.stringify(body), contentType: "application/json", send}, await send());
  }

  private async rawCall(method: string, path: string, body?: unknown, signal?: AbortSignal): Promise<Response> {
    const response = await fetch(`${backendURL}${path}`, {
      method,
      headers: {
        cookie: this.cookieHeader(),
        origin: new URL(backendURL).origin,
        "x-xsrf-token": this.cookies.get("XSRF-TOKEN") ?? "",
        ...(body === undefined ? {} : { "content-type": "application/json" }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      redirect: "manual",
      signal,
    });
    this.take(response);
    return response;
  }

  /** `call` that must answer 2xx; the JSON body (or null for 204). */
  async ok<T = unknown>(method: string, path: string, body?: unknown): Promise<T> {
    const response = await this.call(method, path, body);
    const text = await response.text();
    expect(response.ok, `${method} ${path} → ${response.status} ${text}`).toBe(true);
    return (text === "" ? null : JSON.parse(text)) as T;
  }

  /** `POST /api/uploads` (M5): a multipart mp3 upload with a title; answers the UploadDto. */
  async uploadMp3(file: Buffer, filename: string, title: string): Promise<{ id: string; title: string; durationMs: number }> {
    const form = new FormData();
    form.append("file", new Blob([new Uint8Array(file)], { type: "audio/mpeg" }), filename);
    form.append("title", title);
    const response = await fetch(`${backendURL}/api/uploads`, {
      method: "POST",
      headers: { cookie: this.cookieHeader(), "x-xsrf-token": this.cookies.get("XSRF-TOKEN") ?? "" },
      body: form,
    });
    this.take(response);
    const text = await response.text();
    expect(response.status, `POST /api/uploads → ${response.status} ${text}`).toBe(201);
    return JSON.parse(text) as { id: string; title: string; durationMs: number };
  }

  /** Dev login as `email` (the anonymous GET first sets the XSRF cookie; the login rotates the session). */
  static async login(email: string): Promise<ApiSession> {
    const session = new ApiSession();
    await session.call("GET", "/api/me");
    expect((await session.call("POST", "/api/dev/login", { email })).status, "POST /api/dev/login").toBe(204);
    await session.call("GET", "/api/me");
    return session;
  }

  /** A new account with a nickname and the default avatar: past onboarding, ready to join the world. */
  static async onboarded(name: string, label = "bot"): Promise<ApiSession> {
    const session = await ApiSession.login(uniqueEmail(label));
    await session.ok("PUT", "/api/me/nickname", { name });
    await session.ok("PUT", "/api/me/avatar", avatarManifest.default);
    return session;
  }

  /** The bootstrap admin (onboarded on first use; later logins keep the account). */
  static async admin(): Promise<ApiSession> {
    const session = await ApiSession.login(E2E_ADMIN_EMAIL);
    const me = await session.ok<{ role: string; onboarding: string }>("GET", "/api/me");
    expect(me.role, "the bootstrap email is ADMIN").toBe("ADMIN");
    if (me.onboarding !== "COMPLETE") {
      await session.ok("PUT", "/api/me/nickname", { name: "다락지기" });
      await session.ok("PUT", "/api/me/avatar", avatarManifest.default);
    }
    return session;
  }
}

export type Allocation = { studioId: string; floor: number; slot: number };
type AdminStudio = { id: string; kind: "PUBLIC" | "ALLOCATED"; name: string };
type AdminApplication = { id: string; name: string };

/** Admin side of an allocation: the pending application named `name` is approved. */
export async function approveByName(admin: ApiSession, name: string): Promise<Allocation> {
  const pending = await admin.ok<AdminApplication[]>("GET", "/api/admin/studio-applications");
  const application = pending.find((a) => a.name === name);
  expect(application, `pending application ${name}`).toBeDefined();
  return admin.ok<Allocation>("POST", `/api/admin/studio-applications/${application?.id ?? ""}/approve`);
}

/**
 * Revokes every allocated studio whose name starts with `prefix` (scenario cleanup, so reruns start from empty slots).
 * Every revoke is attempted before any failure is reported (final review M23): one failure does not leave the others.
 */
export async function revokeAllNamed(admin: ApiSession, prefix: string) {
  const studios = await admin.ok<AdminStudio[]>("GET", "/api/admin/studios");
  const failures: string[] = [];
  for (const studio of studios.filter((s) => s.kind === "ALLOCATED" && s.name.startsWith(prefix))) {
    try {
      await admin.ok("POST", `/api/admin/studios/${studio.id}/revoke`, { reason: "e2e 정리" });
    } catch (error) {
      failures.push(`${studio.name}: ${String(error)}`);
    }
  }
  expect(failures, "every revoke succeeded").toEqual([]);
}

/** Init shape of a ClientMessage body (plain objects, as `create` accepts them). */
export type ClientBodyInit = NonNullable<NonNullable<Parameters<typeof create<typeof ClientMessageSchema>>[1]>["body"]>;

/** A bare socket client: joins the world, records every ServerMessage, sends what it is told. */
export class BotSocket {
  readonly frames: ServerMessage[] = [];
  userId = "";
  /** Where the server last put this bot (join, studio entry or exit). */
  position = { x: 0, y: 0 };
  corrections = 0;
  private inputSeq = 0;
  private readonly socket: WebSocket;
  closed = false;
  /** How the socket ended (close event), for failure messages. */
  closeInfo: { code: number; reason: string } | null = null;
  private readonly openedAt = Date.now();

  private constructor(session: ApiSession, onFrame?: (message: ServerMessage, at: number) => void) {
    this.socket = new WebSocket(`${backendURL.replace(/^http/u, "ws")}/ws`, {
      headers: { cookie: session.cookieHeader(), origin: pageOrigin },
    } as never);
    this.socket.binaryType = "arraybuffer";
    this.socket.onopen = () => this.send({ case: "joinWorld", value: {} });
    this.socket.onmessage = (event) => {
      const message = fromBinary(ServerMessageSchema, new Uint8Array(event.data as ArrayBuffer));
      const snapshot =
        message.body.case === "snapshot"
          ? message.body.value
          : message.body.case === "studioEntered" || message.body.case === "studioExited"
            ? message.body.value.snapshot
            : undefined;
      if (snapshot) {
        this.userId = snapshot.selfUserId;
        const self = snapshot.presences.find((p) => p.userId === snapshot.selfUserId);
        if (self) this.position = { x: self.x, y: self.y };
      }
      if (message.body.case === "positionCorrection") this.corrections++;
      this.frames.push(message);
      onFrame?.(message, Date.now());
    };
    this.socket.onclose = (event: { code: number; reason: string }) => {
      this.closed = true;
      this.closeInfo = { code: event.code, reason: event.reason };
    };
  }

  /**
   * Opens a socket for `session` and waits for its join snapshot (floor 1). A walk waits two ticks before its first
   * Move (a placement starts with an empty move budget, final review M24, like the load harness).
   */
  static async join(session: ApiSession, onFrame?: (message: ServerMessage, at: number) => void): Promise<BotSocket> {
    const bot = new BotSocket(session, onFrame);
    await expect.poll(() => bot.userId, { timeout: 15_000, message: "the bot's join snapshot" }).not.toBe("").catch((error: unknown) => {
      // What the socket did instead (no snapshot): its state, close code and every frame it got.
      throw new Error(`${String(error)}\nbot socket after ${Date.now() - bot.openedAt} ms: ${bot.state()}`);
    });
    return bot;
  }

  /** readyState, close code and the frames received (case and seq), for failure messages. */
  state() {
    const frames = this.frames.map((m) => `${m.body.case ?? "?"}#${m.seq}${m.body.case === "error" ? `:${m.body.value.code}` : ""}`);
    return JSON.stringify({ readyState: this.socket.readyState, close: this.closeInfo, frames });
  }

  send(body: ClientBodyInit) {
    expect(this.socket.readyState, "bot socket open").toBe(WebSocket.OPEN);
    this.socket.send(toBinary(ClientMessageSchema, create(ClientMessageSchema, { body })));
  }

  /** The first frame from index `from` on that `match`es (polled). */
  async next(match: (m: ServerMessage) => boolean, from = 0, timeout = 15_000): Promise<ServerMessage> {
    await expect.poll(() => this.frames.slice(from).some(match), { timeout }).toBe(true);
    return this.frames.slice(from).find(match) as ServerMessage;
  }

  /**
   * Walks in a straight line to (x, y) like a real client: a Move every 50 ms at 100 px/s (under the server's
   * 128 px/s + 20 %), the last one stopping. The caller picks a line that crosses no blocked cell.
   */
  async walkTo(x: number, y: number) {
    const step = 5;
    let { x: cx, y: cy } = this.position;
    if (cx === x && cy === y) return;
    // Two ticks first: after a placement (join, studio entry or exit) the move budget starts empty.
    await new Promise((resolve) => setTimeout(resolve, 100));
    while (cx !== x || cy !== y) {
      cx += Math.sign(x - cx) * Math.min(step, Math.abs(x - cx));
      cy += Math.sign(y - cy) * Math.min(step, Math.abs(y - cy));
      const moving = cx !== x || cy !== y;
      this.send({ case: "move", value: { x: cx, y: cy, facing: Facing.LEFT, moving, inputSeq: ++this.inputSeq } });
      await new Promise((resolve) => setTimeout(resolve, 50));
    }
    this.position = { x, y };
    // A correction for the last Moves may still be on its way (final review M24): wait for an actor reply sent after
    // them first. The socket's outbound queue is FIFO and the actor handles commands in order, so once the FloorList
    // has arrived, any correction for these Moves has too. (A Pong is no barrier: the handler answers Ping itself.)
    await this.actorBarrier();
    expect(this.corrections, "the server accepted the walk").toBe(0);
  }

  private lastBarrierAt = 0;

  /** ListFloors → FloorList, an actor reply; at most one per 500 ms (the server allows two a second per socket). */
  private async actorBarrier() {
    const wait = this.lastBarrierAt + 500 - Date.now();
    if (wait > 0) await new Promise((resolve) => setTimeout(resolve, wait));
    this.lastBarrierAt = Date.now();
    const from = this.frames.length;
    this.send({ case: "listFloors", value: {} });
    await this.next((m) => m.body.case === "floorList", from);
  }

  /** EnterStudio; resolves with the direct reply (StudioEntered or an Error). */
  async enter(studioId: string, password = ""): Promise<ServerMessage> {
    const from = this.frames.length;
    this.send({ case: "enterStudio", value: { studioId, password } });
    return this.next((m) => m.body.case === "studioEntered" || m.body.case === "error", from);
  }

  /** LeaveStudio; resolves with StudioExited. */
  async leave(): Promise<ServerMessage> {
    const from = this.frames.length;
    this.send({ case: "leaveStudio", value: {} });
    return this.next((m) => m.body.case === "studioExited", from);
  }

  /** A Ping answered by a Pong: the socket is still open and served. */
  async ping() {
    const from = this.frames.length;
    this.send({ case: "ping", value: { clientSentAtMs: BigInt(Date.now()) } });
    await this.next((m) => m.body.case === "pong", from);
  }

  close() {
    this.socket.close(1000);
  }
}
