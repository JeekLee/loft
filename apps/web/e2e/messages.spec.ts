import { Facing } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import type { components } from "../src/shared/api/http/schema";
import { clickVisibleMap } from "./shell";
import { fakeWorld, gotoWorld, ownAvatar, waitForCameraSettled, type FakeWorld } from "./support";

/** M22 W1: 쪽지함 (⑤ ⑧ ⑨), 새 쪽지 (④), avatar popover / people ⋯ (③), routed REST + fakeWorld MessagesChanged pushes. */
type Summary = components["schemas"]["ConversationSummary"];
type Item = components["schemas"]["MessageItem"];
type Counterpart = components["schemas"]["Counterpart"];
const evidence = process.env.LOFT_E2E_EVIDENCE_DIR;
const ME = "00000000-0000-4000-8000-0000000000aa";
const LUNA: Counterpart = { userId: "00000000-0000-4000-8000-0000000000b1", displayName: "루나", tag: "2620", friend: false, deleted: false };
const SAND: Counterpart = { userId: "00000000-0000-4000-8000-0000000000b2", displayName: "모래", tag: "0415", friend: true, deleted: false };
const DUSK: Counterpart = { userId: "00000000-0000-4000-8000-0000000000b3", displayName: "노을", tag: "0001", friend: false, deleted: false };
const PEOPLE = [LUNA, SAND, DUSK];
const minutesAgo = (n: number) => new Date(Date.now() - n * 60_000).toISOString();

type Conversation = { summary: Summary; messages: Item[]; readUpTo: string | null };
/** Just enough of S1's REST (R10) to drive the screens; ids are UUIDv7-like strings that sort in time order. */
async function messageServer(page: Page) {
  let next = 100;
  const id = () => `019a0000-0000-7000-8000-${String(++next).padStart(12, "0")}`;
  const conversations = new Map<string, Conversation>();
  const requests = { read: [] as { id: string; upTo: string }[], sent: [] as { recipientId: string; body: string; clientId: string }[], friendRequests: [] as unknown[], blocks: [] as string[] };
  const blocked = new Set<string>();
  const refusals = new Map<string, string>([[DUSK.userId, "MSG-005"]]);
  const view = (c: Conversation): Summary => ({ ...c.summary, canSend: !refusals.has(c.summary.counterpart.userId) && !blocked.has(c.summary.counterpart.userId), refusal: blocked.has(c.summary.counterpart.userId) ? "MSG-006" : refusals.get(c.summary.counterpart.userId) ?? null });
  // R33: the person, with whether I can send to them right now (same rules as a summary).
  const reach = (counterpart: Counterpart) => ({ ...counterpart, canSend: !refusals.has(counterpart.userId) && !blocked.has(counterpart.userId), refusal: blocked.has(counterpart.userId) ? "MSG-006" : refusals.get(counterpart.userId) ?? null });
  const unread = () => [...conversations.values()].filter(c => c.summary.unreadCount > 0).length;
  const list = () => [...conversations.values()].sort((a, b) => (b.summary.lastMessage?.createdAt ?? "").localeCompare(a.summary.lastMessage?.createdAt ?? "")).map(view);
  const seed = (counterpart: Counterpart, lines: { from: "me" | "them"; body: string; at: string }[], unreadCount: number) => {
    const conversationId = `conv-${counterpart.displayName}`;
    const messages = lines.map(line => ({ kind: "TEXT" as const, gatheringId: null, id: id(), conversationId, senderId: line.from === "me" ? ME : counterpart.userId, body: line.body, createdAt: line.at })).reverse();
    const last = messages[0]!;
    conversations.set(conversationId, { messages, readUpTo: null, summary: { id: conversationId, counterpart, unreadCount, canSend: true, refusal: null,
      lastMessage: { kind: "TEXT", id: last.id, senderIsMe: last.senderId === ME, preview: last.body.split("\n")[0]!, createdAt: last.createdAt } } });
    return conversationId;
  };
  const add = (conversationId: string, senderId: string, body: string): Item => {
    const c = conversations.get(conversationId)!;
    const item: Item = { kind: "TEXT", gatheringId: null, id: id(), conversationId, senderId, body, createdAt: new Date().toISOString() };
    c.messages.unshift(item);
    c.summary = { ...c.summary, lastMessage: { kind: "TEXT", id: item.id, senderIsMe: senderId === ME, preview: body.split("\n")[0]!, createdAt: item.createdAt }, unreadCount: senderId === ME ? c.summary.unreadCount : c.summary.unreadCount + 1 };
    return item;
  };
  await page.route(/\/api\/me\/conversations(\/|\?|$)/, async route => {
    const url = new URL(route.request().url());
    const path = decodeURIComponent(url.pathname.replace("/api/me/conversations", ""));
    const thread = /^\/([^/]+)\/messages$/.exec(path), read = /^\/([^/]+)\/read$/.exec(path), withUser = /^\/with\/([^/]+)$/.exec(path);
    if (path === "") return route.fulfill({ json: { items: list(), unreadConversations: unread(), nextBefore: null } });
    if (thread) {
      const c = conversations.get(thread[1]!);
      return c ? route.fulfill({ json: { conversation: view(c), items: c.messages, counterpartReadUpTo: c.readUpTo, nextBefore: null } }) : route.fulfill({ status: 404, json: { code: "MSG-009" } });
    }
    if (read) {
      const c = conversations.get(read[1]!)!;
      const { upTo } = route.request().postDataJSON() as { upTo: string };
      requests.read.push({ id: read[1]!, upTo });
      c.summary = { ...c.summary, unreadCount: 0 };
      return route.fulfill({ json: { unreadConversations: unread(), conversation: view(c) } });
    }
    if (withUser) {
      const c = [...conversations.values()].find(c => c.summary.counterpart.userId === withUser[1]);
      return route.fulfill({ json: { conversation: c ? view(c) : null, counterpart: reach(PEOPLE.find(p => p.userId === withUser[1])!) } });
    }
    return route.fulfill({ status: 404, json: { code: "COM-404" } });
  });
  await page.route("**/api/me/messages", async route => {
    const body = route.request().postDataJSON() as { recipientId: string; body: string; clientId: string };
    requests.sent.push(body);
    const counterpart = PEOPLE.find(p => p.userId === body.recipientId)!;
    if (blocked.has(counterpart.userId)) return route.fulfill({ status: 403, json: { code: "MSG-006", message: "차단한 사람에게는 쪽지를 보낼 수 없어요" } });
    const refusal = refusals.get(counterpart.userId);
    if (refusal) return route.fulfill({ status: 403, json: { code: refusal, message: "refused" } });
    let c = [...conversations.values()].find(c => c.summary.counterpart.userId === counterpart.userId);
    if (!c) {
      const conversationId = `conv-${counterpart.displayName}`;
      c = { messages: [], readUpTo: null, summary: { id: conversationId, counterpart, lastMessage: null, unreadCount: 0, canSend: true, refusal: null } };
      conversations.set(conversationId, c);
    }
    const message = add(c.summary.id, ME, body.body);
    return route.fulfill({ status: 201, json: { message, conversation: view(c) } });
  });
  await page.route("**/api/messages/recipients?*", route => {
    const handle = new URL(route.request().url()).searchParams.get("handle");
    const counterpart = PEOPLE.find(p => `${p.displayName}#${p.tag}` === handle);
    return counterpart ? route.fulfill({ json: { counterpart: reach(counterpart) } }) : route.fulfill({ status: 404, json: { code: "MSG-002", message: "찾을 수 없는 사람이에요" } });
  });
  await page.route("**/api/friends/requests", route => { requests.friendRequests.push(route.request().postDataJSON()); return route.fulfill({ status: 201, json: { result: "SENT" } }); });
  await page.route("**/api/me/blocks/*", route => {
    const userId = decodeURIComponent(new URL(route.request().url()).pathname.split("/").at(-1)!);
    requests.blocks.push(userId);
    blocked.add(userId);
    return route.fulfill({ status: 204 });
  });
  return { conversations, requests, seed, add, view, unread };
}
type Server = Awaited<ReturnType<typeof messageServer>>;

/** The server's MessagesChanged (direct, seq 0) as the receiver sees it. */
function push(world: FakeWorld, server: Server, conversationId: string, added: Item[], counterpartReadUpTo?: string) {
  const s = server.view(server.conversations.get(conversationId)!);
  world.send({ body: { case: "messagesChanged", value: {
    conversation: { id: s.id, counterpart: { ...s.counterpart, displayName: s.counterpart.displayName ?? undefined, tag: s.counterpart.tag ?? undefined },
      lastMessage: s.lastMessage ? { ...s.lastMessage, createdAtMs: BigInt(Date.parse(s.lastMessage.createdAt)) } : undefined,
      unreadCount: s.unreadCount, canSend: s.canSend, refusal: s.refusal ?? undefined },
    added: added.map(item => ({ ...item, gatheringId: item.gatheringId ?? undefined, createdAtMs: BigInt(Date.parse(item.createdAt)) })),
    counterpartReadUpTo, unreadConversations: server.unread(),
  } } });
}

async function setup(page: Page) {
  await page.route("**/api/me", route => route.fulfill({ json: { id: ME, email: "me@example.com", role: "USER", nickname: { name: "하늘", tag: "8400", display: "하늘#8400" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404 }));
  await page.route("**/api/friends", route => route.fulfill({ json: { friends: [{ user: { userId: SAND.userId, nickname: "모래", tag: "0415", avatar: avatar.default }, presence: { status: "ONLINE", floor: { id: "1", number: 1 }, studio: null, performing: null }, studio: null }], received: [], sent: [], acceptsRequests: true } }));
  const server = await messageServer(page);
  const sand = server.seed(SAND, [{ from: "them", body: "어제 공연 진짜 좋았어", at: minutesAgo(60 * 20) }, { from: "me", body: "고마워! 다음엔 같이 해", at: minutesAgo(60 * 19) }, { from: "them", body: "오늘 저녁에 시간 돼?", at: minutesAgo(4) }, { from: "them", body: "오늘 9시에 같이 들을래?", at: minutesAgo(3) }], 2);
  const luna = server.seed(LUNA, [{ from: "them", body: "아까 홀에서 튼 곡 제목 알 수 있을까요?", at: minutesAgo(10) }], 1);
  const world = await fakeWorld(page, {
    snapshot: () => ({ seq: 1n, selfUserId: ME, floor: { floorId: "1", number: 1, mapId: "hall-1f" },
      presences: [{ userId: ME, displayName: "하늘", tag: "8400", x: 144, y: 144, facing: Facing.DOWN, appearance: avatar.default },
        { userId: LUNA.userId, displayName: "루나", tag: "2620", x: 240, y: 144, facing: Facing.DOWN, appearance: avatar.default }] }),
  });
  await gotoWorld(page, { mapId: "hall-1f" });
  return { server, world, sand, luna };
}
const envelope = (page: Page, count: number) => page.getByRole("button", { name: `쪽지함 · 안 읽은 대화 ${count}개` });
const messagesDialog = (page: Page) => page.getByRole("dialog", { name: "쪽지함" });
const shot = async (page: Page, name: string) => { if (evidence) await page.screenshot({ path: `${evidence}/${name}.png` }); };

for (const phone of [false, true]) {
  const size = phone ? { width: 412, height: 915 } : { width: 1920, height: 1080 };
  const tag = phone ? "phone 412" : "desktop 1920";

  test(`${tag}: ✉ → list → thread, send, 읽음, a live message while open and while closed`, async ({ page }) => {
    await page.setViewportSize(size);
    const { server, world, luna, sand } = await setup(page);
    await expect(envelope(page, 2)).toHaveText("2");
    // ✉ · 🔔 · ⚙ in that order on one row.
    const [mail, bell, gear] = await Promise.all([envelope(page, 2).boundingBox(), page.getByRole("button", { name: /^알림/ }).boundingBox(), page.getByRole("link", { name: "설정" }).boundingBox()]);
    expect(mail!.x + mail!.width).toBeLessThanOrEqual(bell!.x);
    expect(bell!.x + bell!.width).toBeLessThanOrEqual(gear!.x);
    expect(Math.abs(mail!.y - bell!.y)).toBeLessThanOrEqual(1);
    expect(mail!.height).toBeGreaterThanOrEqual(44);
    await envelope(page, 2).click();
    const dialog = messagesDialog(page);
    await expect(dialog.getByRole("button", { name: "+ 새 쪽지" })).toBeVisible();
    const lunaRow = dialog.getByRole("button", { name: /루나/ });
    await expect(lunaRow.getByText("친구 아님")).toBeVisible();
    await expect(dialog.getByRole("button", { name: /모래/ })).toBeVisible();
    if (!phone) await expect(dialog.getByText("90일 지나면 지워져요")).toBeVisible();
    else {
      const box = (await dialog.boundingBox())!;
      expect(box.x).toBe(0);
      expect(box.width).toBe(size.width);
      expect((await lunaRow.boundingBox())!.height).toBeGreaterThanOrEqual(44);
      await shot(page, "08-phone-list-412");
    }
    expect(server.requests.read).toEqual([]);
    await lunaRow.click();
    const thread = dialog.getByRole("region", { name: "루나" });
    await expect(thread.getByText("아까 홀에서 튼 곡 제목 알 수 있을까요?")).toBeVisible();
    await expect(thread.getByText("친구가 아닌 사람이에요.")).toBeVisible();
    await expect.poll(() => server.requests.read).toEqual([{ id: luna, upTo: server.conversations.get(luna)!.messages[0]!.id }]);
    await expect(envelope(page, 1)).toBeAttached();
    const field = thread.getByRole("textbox", { name: "쪽지 쓰기 (500자까지)" });
    await field.click();
    await page.keyboard.type("안녕하세요");
    await page.keyboard.press("Shift+Enter");
    await page.keyboard.type("Shift+Enter 로 두 줄");
    await expect(thread.getByText(`${[..."안녕하세요\nShift+Enter 로 두 줄"].length} / 500`)).toBeVisible();
    await page.keyboard.press("Enter");
    await expect.poll(() => server.requests.sent.map(s => s.body)).toEqual(["안녕하세요\nShift+Enter 로 두 줄"]);
    const mine = thread.locator("[data-own]").last();
    await expect(mine).toContainText("안녕하세요");
    await expect(field).toHaveValue("");
    // The other side reads it: the read receipt push moves 읽음.
    const sentId = server.conversations.get(luna)!.messages[0]!.id;
    server.conversations.get(luna)!.readUpTo = sentId;
    push(world, server, luna, [], sentId);
    await expect(mine.getByText(/· 읽음$/)).toBeVisible();
    if (phone) await shot(page, "09-phone-thread-412"); else await shot(page, "05-messages-1920");
    // A live message into the open thread is read at once (R24).
    const live = server.add(luna, LUNA.userId, "지금 홀로 갈게요");
    push(world, server, luna, [live]);
    await expect(thread.getByText("지금 홀로 갈게요")).toBeVisible();
    await expect.poll(() => server.requests.read.at(-1)).toEqual({ id: luna, upTo: live.id });
    await expect(envelope(page, 1)).toBeAttached();
    // Closed: a new message only raises the badge.
    if (phone) await dialog.getByRole("button", { name: "닫기" }).click(); else await page.keyboard.press("Escape");
    await expect(dialog).toHaveCount(0);
    const reads = server.requests.read.length;
    push(world, server, sand, [server.add(sand, SAND.userId, "답장 기다릴게")]);
    await expect(envelope(page, 1)).toHaveText("1");
    const other = server.add(luna, LUNA.userId, "하나 더");
    push(world, server, luna, [other]);
    await expect(envelope(page, 2)).toHaveText("2");
    expect(server.requests.read.length).toBe(reads);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  });

  test(`${tag}: 새 쪽지 by 닉네임#태그 — not found, a refusal, then a send that opens the thread`, async ({ page }) => {
    await page.setViewportSize(size);
    const { server } = await setup(page);
    await envelope(page, 2).click();
    await messagesDialog(page).getByRole("button", { name: "+ 새 쪽지" }).click();
    const compose = page.getByRole("dialog", { name: "새 쪽지" });
    await expect(compose.getByText("닉네임#태그로 찾아요. 친구가 아니어도 보낼 수 있어요. 상대가 쪽지를 받지 않게 해 두었으면 보낼 수 없어요.")).toBeVisible();
    const recipient = compose.getByRole("textbox", { name: "받는 사람" });
    await recipient.fill("없는사람#0000");
    await recipient.press("Enter");
    await expect(compose.getByRole("alert")).toHaveText("찾을 수 없는 사람이에요");
    // R33: no conversation yet, and still the refusal shows right after the lookup, before anything is sent.
    await recipient.fill("노을#0001");
    await recipient.press("Enter");
    await expect(compose.locator("[data-recipient]")).toContainText("노을#0001");
    await expect(compose.getByRole("alert")).toHaveText("친구에게서만 쪽지를 받는 사람이에요");
    await compose.getByRole("textbox", { name: "내용" }).fill("안녕하세요");
    await expect(compose.getByRole("button", { name: "보내기" })).toBeDisabled();
    await recipient.fill("루나#2620");
    await recipient.press("Enter");
    await expect(compose.locator("[data-recipient]")).toContainText("루나#2620");
    await expect(compose.locator("[data-recipient]")).toContainText("친구 아님");
    await compose.getByRole("textbox", { name: "내용" }).fill("아까 홀에서 튼 곡 제목 알 수 있을까요?");
    await expect(compose.getByText(`${[..."아까 홀에서 튼 곡 제목 알 수 있을까요?"].length} / 500`)).toBeVisible();
    await shot(page, phone ? "04-new-message-412" : "04-new-message-1920");
    await compose.getByRole("button", { name: "보내기" }).click();
    await expect(compose).toHaveCount(0);
    await expect.poll(() => server.requests.sent.map(s => [s.recipientId, s.body])).toEqual([[LUNA.userId, "아까 홀에서 튼 곡 제목 알 수 있을까요?"]]);
    await expect(messagesDialog(page).getByRole("region", { name: "루나" }).locator("[data-own]")).toHaveCount(1);
  });

  test(`${tag}: avatar popover → ✉ 쪽지 보내기 opens the conversation`, async ({ page }) => {
    await page.setViewportSize(size);
    const { world } = await setup(page);
    await clickVisibleMap(page, 240, 134, { beforeRead: () => waitForCameraSettled(page) });
    const popover = page.getByRole("dialog", { name: "루나#2620" });
    await expect(popover.getByText("친구 아님")).toBeVisible();
    const item = popover.getByRole("button", { name: "✉ 쪽지 보내기" });
    await expect(item).toBeVisible();
    expect((await item.boundingBox())!.height).toBeGreaterThanOrEqual(44);
    expect(world.sent.filter(message => message.body.case === "move")).toHaveLength(0);
    const box = (await popover.boundingBox())!;
    if (phone) {
      expect(box.x).toBe(0);
      expect(Math.round(box.y + box.height)).toBe(size.height);
    } else {
      // Inside the visible map: left of the open side panel, inside the window.
      const panel = (await page.locator("[data-shell-panel]").boundingBox())!;
      expect(box.x).toBeGreaterThanOrEqual(0);
      expect(box.y).toBeGreaterThanOrEqual(0);
      expect(box.x + box.width).toBeLessThanOrEqual(panel.x);
      expect(box.y + box.height).toBeLessThanOrEqual(size.height);
    }
    await shot(page, phone ? "03-avatar-sheet-412" : "03-avatar-popover-1920");
    await item.click();
    await expect(messagesDialog(page).getByRole("region", { name: "루나" }).getByText("아까 홀에서 튼 곡 제목 알 수 있을까요?")).toBeVisible();
  });
}

test("desktop 1920: people ⋯ menu → ✉ 쪽지 보내기 opens an empty thread whose first send creates the conversation", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  const { server, luna } = await setup(page);
  server.conversations.delete(luna);
  await page.getByRole("tab", { name: /^사람/u }).click();
  await page.getByRole("tabpanel").getByRole("button", { name: "루나 메뉴" }).click();
  const first = page.getByRole("menuitem").first();
  await expect(first).toHaveText("✉ 쪽지 보내기");
  await shot(page, "03-people-menu-1920");
  await first.click();
  const thread = messagesDialog(page).getByRole("region", { name: "루나" });
  await expect(thread.locator("[data-own]")).toHaveCount(0);
  await thread.getByRole("textbox", { name: "쪽지 쓰기 (500자까지)" }).fill("처음 보내요");
  await thread.getByRole("button", { name: "보내기" }).click();
  await expect(thread.locator("[data-own]")).toHaveText(/처음 보내요/);
  // The first send created the conversation: it is listed and selected.
  await expect(messagesDialog(page).locator('[aria-current="true"]')).toContainText("루나");
});

test("desktop 1920: the non-friend bar sends a friend request and blocks; the composer then shows the refusal", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  const { server } = await setup(page);
  await envelope(page, 2).click();
  await messagesDialog(page).getByRole("button", { name: /루나/ }).click();
  const thread = messagesDialog(page).getByRole("region", { name: "루나" });
  await thread.getByRole("button", { name: "친구 신청" }).click();
  await expect.poll(() => server.requests.friendRequests).toEqual([{ userId: LUNA.userId }]);
  await thread.getByRole("button", { name: "차단" }).click();
  await expect.poll(() => server.requests.blocks).toEqual([LUNA.userId]);
  await expect(thread.getByRole("alert")).toHaveText("차단한 사람에게는 쪽지를 보낼 수 없어요");
  await expect(thread.getByRole("textbox", { name: "쪽지 쓰기 (500자까지)" })).toBeDisabled();
});

test("desktop 1920: typing WASD, arrows and E in the composer never moves the avatar (R23)", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  const { world } = await setup(page);
  const before = (await ownAvatar(page))!;
  await envelope(page, 2).click();
  await messagesDialog(page).getByRole("button", { name: /모래/ }).click();
  const field = messagesDialog(page).getByRole("textbox", { name: "쪽지 쓰기 (500자까지)" });
  await field.click();
  for (const key of ["w", "a", "s", "d", "e", "ArrowUp", "ArrowLeft", "ArrowDown", "ArrowRight"]) await page.keyboard.press(key);
  await expect(field).toHaveValue("wasde");
  // Hold D in the field across rendered frames (the map moves the avatar per frame): nothing may move.
  await page.keyboard.down("d");
  await page.evaluate(() => new Promise<void>(resolve => { let n = 0; const tick = () => (++n >= 30 ? resolve() : requestAnimationFrame(tick)); requestAnimationFrame(tick); }));
  await page.keyboard.up("d");
  expect(world.sent.filter(message => message.body.case === "move")).toHaveLength(0);
  const after = (await ownAvatar(page))!;
  expect({ x: after.x, y: after.y }).toEqual({ x: before.x, y: before.y });
});

test("desktop 1920: a new message never pulls me down while I read history; at the bottom it follows (M1)", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  const { server, world, sand } = await setup(page);
  for (let n = 0; n < 24; n++) server.add(sand, n % 2 ? ME : SAND.userId, `이전 쪽지 ${n}`);
  await envelope(page, 2).click();
  await messagesDialog(page).getByRole("button", { name: /모래/ }).click();
  const scroller = messagesDialog(page).locator("[data-message-thread]");
  await expect(scroller.getByText("이전 쪽지 23")).toBeVisible();
  const atBottom = () => scroller.evaluate(el => el.scrollHeight - el.scrollTop - el.clientHeight < 8);
  await expect.poll(atBottom).toBe(true);
  await scroller.evaluate(el => { el.scrollTop = 0; el.dispatchEvent(new Event("scroll")); });
  push(world, server, sand, [server.add(sand, SAND.userId, "읽는 중에 온 쪽지")]);
  await expect(scroller.getByText("읽는 중에 온 쪽지")).toBeAttached();
  expect(await scroller.evaluate(el => el.scrollTop)).toBe(0);
  await scroller.evaluate(el => { el.scrollTop = el.scrollHeight; el.dispatchEvent(new Event("scroll")); });
  push(world, server, sand, [server.add(sand, SAND.userId, "바닥에서 받은 쪽지")]);
  await expect(scroller.getByText("바닥에서 받은 쪽지")).toBeVisible();
  await expect.poll(atBottom).toBe(true);
});


/** M22 R26/R36: 신고 a received message from the non-friend bar (the newest received one) or a bubble's ⋯ 쪽지 메뉴. */
for (const phone of [false, true]) {
  const size = phone ? { width: 412, height: 915 } : { width: 1920, height: 1080 };
  const tag = phone ? "phone 412" : "desktop 1920";

  test(`${tag}: 신고 from the non-friend bar and from a received bubble opens the report dialog in message mode`, async ({ page }) => {
    await page.setViewportSize(size);
    const reports: { id: string; body: unknown }[] = [];
    await page.route("**/api/me/messages/*/report", route => {
      reports.push({ id: decodeURIComponent(new URL(route.request().url()).pathname.split("/").at(-2)!), body: route.request().postDataJSON() });
      return route.fulfill({ status: 201, json: { id: `report-${reports.length}` } });
    });
    const { server, luna } = await setup(page);
    server.add(luna, LUNA.userId, "이 링크 들어가 보세요\nhttps://example.com/free");
    server.add(luna, ME, "누구세요?");
    const [newest, older] = server.conversations.get(luna)!.messages.filter(item => item.senderId === LUNA.userId);
    await envelope(page, 2).click();
    const dialog = messagesDialog(page);
    await dialog.getByRole("button", { name: /루나/ }).click();
    const thread = dialog.getByRole("region", { name: "루나" });
    await expect(thread.getByText("누구세요?")).toBeVisible();

    // The bar reports the newest received message, quoted as plain text.
    await thread.getByRole("button", { name: "신고", exact: true }).click();
    const report = page.getByRole("dialog", { name: "루나 신고" });
    await expect(report).toBeVisible();
    await expect(report.getByTestId("report-message-quote")).toHaveText("이 링크 들어가 보세요\nhttps://example.com/free");
    await expect(report.getByRole("link")).toHaveCount(0);
    await shot(page, phone ? "R-dialog-412" : "R-dialog-1920");
    await report.getByRole("radio", { name: "스팸·광고" }).check();
    await report.getByRole("button", { name: "신고하기" }).click();
    await expect(page.getByText("신고했어요. 운영자가 확인할게요")).toBeVisible();
    await expect(report).toBeHidden();
    expect(reports).toEqual([{ id: newest!.id, body: { reason: "SPAM" } }]);
    // Reporting blocks nothing and keeps the conversation open.
    expect(server.requests.blocks).toEqual([]);
    await expect(thread.getByText("누구세요?")).toBeVisible();

    // A single older message from its bubble's ⋯ (hover on desktop, always shown and 44 px on the phone; my bubbles have none).
    const bubble = thread.locator(`[data-message-id="${older!.id}"]`);
    const menuButton = bubble.getByRole("button", { name: "쪽지 메뉴" });
    await expect(thread.locator("[data-own]").getByRole("button", { name: "쪽지 메뉴" })).toHaveCount(0);
    if (phone) {
      await expect(menuButton).toBeVisible();
      const box = (await menuButton.boundingBox())!;
      expect(Math.min(box.width, box.height)).toBeGreaterThanOrEqual(44);
    } else {
      await expect(menuButton).toHaveCSS("opacity", "0");
      await bubble.hover();
      await expect(menuButton).toHaveCSS("opacity", "1");
    }
    await menuButton.click();
    const bubbleMenu = thread.getByRole("menu", { name: "쪽지 메뉴" });
    await expect(bubbleMenu.getByRole("menuitem", { name: "신고" })).toBeVisible();
    await shot(page, phone ? "R-bubble-menu-412" : "R-bubble-menu-1920");
    await bubbleMenu.getByRole("menuitem", { name: "신고" }).click();
    await expect(report.getByTestId("report-message-quote")).toHaveText("아까 홀에서 튼 곡 제목 알 수 있을까요?");
    await shot(page, phone ? "R-bubble-dialog-412" : "R-bubble-dialog-1920");
    await report.getByRole("radio", { name: "기타" }).check();
    await report.getByRole("textbox").fill("계속 링크를 보내요");
    await report.getByRole("button", { name: "신고하기" }).click();
    await expect(report).toBeHidden();
    expect(reports[1]).toEqual({ id: older!.id, body: { reason: "OTHER", detail: "계속 링크를 보내요" } });
  });
}

test("desktop 1920: the bubble ⋯ menu is keyboard reachable (Tab, ArrowDown, Enter)", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await page.route("**/api/me/messages/*/report", route => route.fulfill({ status: 201, json: { id: "report-1" } }));
  await setup(page);
  await envelope(page, 2).click();
  const dialog = messagesDialog(page);
  await dialog.getByRole("button", { name: /루나/ }).click();
  const thread = dialog.getByRole("region", { name: "루나" });
  const menuButton = thread.getByRole("button", { name: "쪽지 메뉴" });
  await expect(menuButton).toHaveCount(1);
  await menuButton.focus();
  await expect(menuButton).toHaveCSS("opacity", "1");
  await page.keyboard.press("ArrowDown");
  await expect(thread.getByRole("menuitem", { name: "신고" })).toBeFocused();
  await page.keyboard.press("Enter");
  await expect(page.getByRole("dialog", { name: "루나 신고" })).toBeVisible();
});

/** FWW m6: a touch tablet wider than the phone layout has no hover, so the received bubble's ⋯ stays visible. */
test.describe("tablet 1024 touch", () => {
  test.use({ viewport: { width: 1024, height: 768 }, hasTouch: true, isMobile: true });
  test("the bubble ⋯ is visible without a hover", async ({ page }) => {
    await setup(page);
    expect(await page.evaluate(() => matchMedia("(hover: none)").matches)).toBe(true);
    await envelope(page, 2).click();
    const dialog = messagesDialog(page);
    await dialog.getByRole("button", { name: /루나/ }).tap();
    const menuButton = dialog.getByRole("region", { name: "루나" }).getByRole("button", { name: "쪽지 메뉴" });
    await expect(menuButton).toHaveCount(1);
    await expect(menuButton).toHaveCSS("opacity", "1");
  });
});
