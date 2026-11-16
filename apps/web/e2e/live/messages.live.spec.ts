import { expect, test } from "./support/diagnostics";
import { E2E_ADMIN_EMAIL } from "./admin-email";
import { devLogin } from "./dev-login";
import { ApiSession } from "./live-client";
import { bell, befriend, composeTo, conversations, DESKTOP, envelope, holdSocket, inbox, inboxRow, ko, lookup, messagesWindow, notifications, openConversation, openMessages, person, PHONE, refusalCopy, releaseSocket, reopen, sendMessage, sent, setReceive, shot, sizes, t, thread } from "./messages-page";
import { closeOpened, runId, track } from "./playback-page";
import { studioTimeFormat } from "../../src/shared/lib/studio/format";
import { pageApi } from "./world-page";

// M22 L (#528): 쪽지 against the real server, scenarios 3, 4, 5 and 7 of the L spec. Every test makes its own people
// through the API (messages-page.ts `person`). Nothing is reloaded: pushes (MessagesChanged 230, NotificationsChanged
// 220) move the badges and rows.

test.use({ actionTimeout: 15_000 });
// Budget (FWW m8, measured 2026-11-17): the longest case here that keeps this default (the daily limit sets its own)
// took max 17.6 s on all cores (n=3 per case, the gate's condition) and 51.6 s pinned to the slow cores 10-13 (n=1):
// 120 s keeps more than 2x margin on the slow cores.
test.beforeEach(() => { test.setTimeout(120_000); });
test.afterEach(closeOpened);

const pushed = (wire: Person["wire"], body: string) =>
  wire.some(f => f.body.case === "messagesChanged" && f.body.value.added.some(m => m.body === body));
type Person = Awaited<ReturnType<typeof person>>;

for (const { phone, size, tag } of sizes) {
  test(`${tag}: a non-friend's messages arrive live on both badges, collapse to one row, open the thread, and the sender sees 읽음`, async ({ browser, baseURL }) => {
    const run = runId();
    const b = await person(browser, baseURL, `받는${run}`, "msg-live-b", size);
    const c = await person(browser, baseURL, `보내${run}`, "msg-live-c", size);
    await expect(envelope(b.page, 0)).toBeVisible();
    await expect(bell(b.page, 0)).toBeVisible();

    // Scenario 3: the first message from a non-friend raises ✉ and 🔔 from 0 to 1 with no reload.
    const first = `처음 보내는 쪽지 ${run}`, second = `두 번째 쪽지 ${run}`;
    await sent(c.page, b.id, first);
    await expect(envelope(b.page, 1)).toBeVisible();
    await expect(bell(b.page, 1)).toBeVisible();
    await shot(b.page, `badges-${phone ? 412 : 1920}`);

    // The second collapses into the same unread row (R15): after its push arrived, still one conversation and one item.
    await sent(c.page, b.id, second);
    await expect.poll(() => pushed(b.wire, second)).toBe(true);
    await expect(envelope(b.page, 1)).toBeVisible();
    await expect(bell(b.page, 1)).toBeVisible();
    expect((await conversations(b.page)).unreadConversations).toBe(1);
    await bell(b.page, 1).click();
    const rows = inboxRow(b.page, t(ko.notification.kind.MESSAGE_RECEIVED, { name: c.name }));
    await expect(rows).toHaveCount(1);
    await expect(rows).toContainText(`${t(ko.notification.kind.MESSAGE_RECEIVED, { name: c.name })} ${t(ko.notification.messageCount, { count: 2 })}`);
    await expect(rows.locator("[data-message-preview]")).toHaveText(t(ko.notification.messagePreview, { preview: second }));
    await expect(inbox(b.page).locator("[data-notification-id]")).toHaveCount(1);
    await shot(b.page, `inbox-two-${phone ? 412 : 1920}`);

    // Scenario 4 set-up: C watches its own thread with B (nothing read yet, so no 읽음).
    await openMessages(c.page, 0);
    const mine = await openConversation(c.page, b.name);
    await expect(mine.locator("[data-own]")).toHaveCount(2);
    await expect(mine.getByText(/· 읽음$/u)).toHaveCount(0);

    // 쪽지 읽기 › opens C's thread; the non-friend bar offers 친구 신청 / 차단.
    await rows.getByRole("button", { name: ko.notification.messageRead, exact: true }).click();
    await expect(inbox(b.page)).toHaveCount(0);
    const theirs = thread(b.page, c.name);
    await expect(theirs.getByText(first, { exact: true })).toBeVisible();
    await expect(theirs.getByText(second, { exact: true })).toBeVisible();
    await expect(theirs.getByText(ko.message.nonFriendBar, { exact: true })).toBeVisible();
    await expect(theirs.getByRole("button", { name: ko.message.friendRequest, exact: true })).toBeVisible();
    await expect(theirs.getByRole("button", { name: ko.message.block, exact: true })).toBeVisible();
    await expect(theirs.getByRole("button", { name: ko.message.report, exact: true })).toBeVisible();
    await shot(b.page, `thread-non-friend-${phone ? 412 : 1920}`);

    // Scenario 4 (R34): the read receipt push puts 읽음 under C's newest message only.
    await expect(mine.locator("[data-own]").last().getByText(/· 읽음$/u)).toBeVisible();
    await expect(mine.getByText(/· 읽음$/u)).toHaveCount(1);
    expect(c.wire.some(f => f.body.case === "messagesChanged" && f.body.value.counterpartReadUpTo !== undefined)).toBe(true);
    await shot(c.page, `read-receipt-sender-${phone ? 412 : 1920}`);
    await expect(envelope(b.page, 0)).toBeAttached();
    expect((await conversations(b.page)).unreadConversations).toBe(0);
    expect([b.navigations(), c.navigations()]).toEqual([0, 0]);
  });
}

for (const { phone, size, tag } of sizes) {
  test(`${tag}: 받지 않기 and a block give the sender the same refusal`, async ({ browser, baseURL }) => {
    const run = runId();
    const b = await person(browser, baseURL, `막는${run}`, "msg-refuse-b");
    const c = await person(browser, baseURL, `거절${run}`, "msg-refuse-c", size);

    // What C learns about B, in the screen and over REST, before and when sending.
    const observe = async (label: string) => {
      const dialog = await composeTo(c.page, 0, b.handle);
      await expect(dialog.getByRole("alert")).toHaveText(refusalCopy("MSG-004"));
      await expect(dialog.getByRole("button", { name: ko.message.send, exact: true })).toBeDisabled();
      await shot(c.page, `refusal-${label}-${phone ? 412 : 1920}`);
      const screen = await dialog.getByRole("alert").textContent();
      await dialog.getByRole("button", { name: ko.message.compose.cancel, exact: true }).click();
      await expect(dialog).toHaveCount(0);
      if (phone) await messagesWindow(c.page).getByRole("button", { name: ko.message.close, exact: true }).click();
      else await c.page.keyboard.press("Escape");
      await expect(messagesWindow(c.page)).toHaveCount(0);
      const refused = await sendMessage(c.page, b.id, `보내 볼게요 ${run}`);
      return { screen, lookup: await lookup(c.page, b.handle), status: refused.status, code: refused.body.code, message: refused.body.message, retryAfter: refused.retryAfter };
    };

    await setReceive(b.page, "NOBODY");
    await b.page.keyboard.press("Escape");
    const nobody = await observe("nobody");
    expect(nobody.status).toBe(403);
    expect(nobody.code).toBe("MSG-004");

    await setReceive(b.page, "EVERYONE");
    await b.page.keyboard.press("Escape");
    await pageApi(b.page, "PUT", `/api/me/blocks/${c.id}`);
    const blocked = await observe("blocked");
    // R7: the block is never revealed — the same copy, status, code, message and lookup as 받지 않기.
    expect(blocked).toEqual(nobody);
    expect((await conversations(b.page)).items).toEqual([]);
  });

  test(`${tag}: 친구만 refuses a non-friend and accepts a friend`, async ({ browser, baseURL }) => {
    const run = runId();
    const b = await person(browser, baseURL, `친만${run}`, "msg-friends-b");
    const c = await person(browser, baseURL, `남남${run}`, "msg-friends-c", size);
    const f = await person(browser, baseURL, `벗님${run}`, "msg-friends-f", size);
    await befriend(f, b);
    await setReceive(b.page, "FRIENDS");
    await b.page.keyboard.press("Escape");

    const refused = await composeTo(c.page, 0, b.handle);
    await expect(refused.getByRole("alert")).toHaveText(refusalCopy("MSG-005"));
    await expect(refused.getByRole("button", { name: ko.message.send, exact: true })).toBeDisabled();
    await shot(c.page, `refusal-friends-only-${phone ? 412 : 1920}`);
    const rest = await sendMessage(c.page, b.id, `친구가 아니에요 ${run}`);
    expect([rest.status, rest.body.code]).toEqual([403, "MSG-005"]);

    const hello = `친구라서 보내요 ${run}`;
    const accepted = await composeTo(f.page, 0, b.handle);
    await expect(accepted.getByRole("alert")).toHaveCount(0);
    await accepted.getByRole("textbox", { name: ko.message.compose.body, exact: true }).fill(hello);
    await accepted.getByRole("button", { name: ko.message.send, exact: true }).click();
    await expect(accepted).toHaveCount(0);
    await expect(thread(f.page, b.name).locator("[data-own]").filter({ hasText: hello })).toHaveCount(1);
    await expect(envelope(b.page, 1)).toBeVisible();
    const list = await conversations(b.page);
    expect(list.items.map(i => [i.counterpart.userId, i.lastMessage?.preview])).toEqual([[f.id, hello]]);
  });
}

/**
 * R37: the only time-based wait in these specs. The daily-limit case needs 20 counting conversations, but R9 lets a
 * sender take 10 send permits per rolling 60 s (system clock; the e2e profile exposes no injectable clock, and live
 * tests the shipped limits). So the 11th send is refused with MSG-008 and its Retry-After (whole seconds, until the
 * oldest permit frees). Waiting for that deadline plus the span the first 10 sends took frees all 10 permits. Never
 * reuse this pattern elsewhere (ruling R37).
 */
async function waitForSendWindow(refusedAt: number, retryAfterSeconds: number, burstMs: number) {
  const until = refusedAt + retryAfterSeconds * 1000 + burstMs;
  await new Promise(resolve => setTimeout(resolve, Math.max(0, until - Date.now())));
}

test("daily limit: the 21st new non-friend conversation is refused", async ({ browser, baseURL }) => {
  // Budget (R37): R9 window 60 s + the 20 people made through the API and the 20 sends (measured locally on all cores:
  // ~6 s, n=1) + world boot and the screen steps (~10 s) → 120 s leaves ~40 s margin for the slow4 gate.
  test.setTimeout(150_000);
  const run = runId();
  const d = await person(browser, baseURL, `많이${run}`, "msg-quota-d");
  const people = await Promise.all(Array.from({ length: 21 }, (_, i) => ApiSession.onboarded(`수신${run}${i}`, "msg-quota-r")));
  const ids = await Promise.all(people.map(async p => (await p.ok<{ id: string; nickname: { tag: string } }>("GET", "/api/me"))));
  const burstStart = Date.now();
  for (let i = 0; i < 10; i++) await sent(d.page, ids[i]!.id, `안녕하세요 ${i}`);
  const burstMs = Date.now() - burstStart;
  const tooFast = await sendMessage(d.page, ids[10]!.id, "안녕하세요 10");
  expect([tooFast.status, tooFast.body.code]).toEqual([429, "MSG-008"]);
  expect(tooFast.retryAfter).not.toBeNull();
  await waitForSendWindow(Date.now(), Number(tooFast.retryAfter), burstMs);
  for (let i = 10; i < 20; i++) await sent(d.page, ids[i]!.id, `안녕하세요 ${i}`);
  // The 21st person: refused in the 새 쪽지 screen before typing (R33) and by the server on send (R8, MSG-007 is
  // checked before the rate).
  const dialog = await composeTo(d.page, 0, `수신${run}20#${ids[20]!.nickname.tag}`);
  await expect(dialog.getByRole("alert")).toHaveText(refusalCopy("MSG-007"));
  await expect(dialog.getByRole("button", { name: ko.message.send, exact: true })).toBeDisabled();
  await shot(d.page, "refusal-daily-limit-1920");
  const refused = await sendMessage(d.page, ids[20]!.id, "스물한 번째");
  expect(refused.body.code).toBe("MSG-007");
  expect((await conversations(d.page)).items).toHaveLength(20);
  // FWW m8: the 412 shot from a phone (touch) context of the same account, like the other 412 shots.
  const dPhone = await reopen(browser, baseURL, d, PHONE);
  const phoneDialog = await composeTo(dPhone.page, 0, `수신${run}20#${ids[20]!.nickname.tag}`);
  await expect(phoneDialog.getByRole("alert")).toHaveText(refusalCopy("MSG-007"));
  await shot(dPhone.page, "refusal-daily-limit-412");
});

test("resume after a dropped socket shows one row and server-matching badges", async ({ browser, baseURL }) => {
  const run = runId();
  const b = await person(browser, baseURL, `다시${run}`, "msg-resume-b", DESKTOP, { socket: true });
  const c = await person(browser, baseURL, `그새${run}`, "msg-resume-c");
  const first = `끊기기 전 ${run}`, meanwhile = `끊긴 사이 ${run}`;
  await sent(c.page, b.id, first);
  await expect(envelope(b.page, 1)).toBeVisible();
  await expect(bell(b.page, 1)).toBeVisible();

  // B has no socket while C sends: the push has nobody to reach, so only the resume can show it.
  await holdSocket(b.page);
  await sent(c.page, b.id, meanwhile);
  const from = b.wire.length;
  // (Re)connect is not an event (M19 R18): the web refetches page one of both lists.
  const listed = b.page.waitForResponse(r => new URL(r.url()).pathname === "/api/me/conversations" && r.request().method() === "GET" && r.ok());
  const inboxed = b.page.waitForResponse(r => new URL(r.url()).pathname === "/api/me/notifications" && !new URL(r.url()).searchParams.has("filter") && r.request().method() === "GET" && r.ok());
  await releaseSocket(b.page);
  // Budget (FWW m8): the snapshot of the new socket came max 1.86 s after the release (all cores n=3, slow cores 10-13
  // n=1, both 1.85-1.86 s: the client's reconnect backoff); 20 s also covers a second backoff step.
  await expect.poll(() => b.wire.slice(from).some(f => f.body.case === "snapshot"), { timeout: 20_000 }).toBe(true);
  await Promise.all([listed, inboxed]);
  expect(b.wire.slice(from).some(f => f.body.case === "messagesChanged"), "nothing replayed on the new socket").toBe(false);

  const server = { messages: await conversations(b.page), inbox: await notifications(b.page) };
  expect(server.messages.unreadConversations).toBe(1);
  expect(server.inbox.unreadCount).toBe(1);
  await expect(envelope(b.page, server.messages.unreadConversations)).toBeVisible();
  await expect(bell(b.page, server.inbox.unreadCount)).toBeVisible();
  await bell(b.page, 1).click();
  const rows = inboxRow(b.page, t(ko.notification.kind.MESSAGE_RECEIVED, { name: c.name }));
  await expect(rows).toHaveCount(1);
  await expect(rows).toContainText(t(ko.notification.messageCount, { count: 2 }));
  await expect(rows.locator("[data-message-preview]")).toHaveText(t(ko.notification.messagePreview, { preview: meanwhile }));
  await expect(inbox(b.page).locator("[data-notification-id]")).toHaveCount(1);
  await b.page.keyboard.press("Escape");
  await openMessages(b.page, 1);
  await expect(messagesWindow(b.page).getByRole("button", { name: new RegExp(`^${c.name}`, "u") })).toHaveCount(1);
  const list = await openConversation(b.page, c.name);
  await expect(list.getByText(first, { exact: true })).toHaveCount(1);
  await expect(list.getByText(meanwhile, { exact: true })).toHaveCount(1);
  expect(b.navigations()).toBe(0);
});

test("a reported message reaches the admin reports page with its snapshot", async ({ browser, baseURL }) => {
  const run = runId();
  const b = await person(browser, baseURL, `신고${run}`, "msg-report-b");
  const c = await person(browser, baseURL, `광고${run}`, "msg-report-c");
  // Plain text with a line break, kept exactly (R14, R26).
  const body = `싸게 팔아요 ${run}\n<b>지금</b> 연락 주세요`;
  const message = await sent(c.page, b.id, body);
  await openMessages(b.page, 1);
  const theirs = await openConversation(b.page, c.name);
  // Desktop shows the ⋯ on hover/focus: hover the received bubble as a person would.
  await theirs.getByText(`싸게 팔아요 ${run}`).hover();
  // R36: the bubble ⋯ menu → 신고 opens the report dialog in message mode.
  // FWW m5: each ⋯ is named "쪽지 메뉴 · <time>"; take the one on this bubble.
  await theirs.locator(`[data-message-id="${message.message.id}"]`).getByRole("button", { name: ko.message.bubbleMenu }).click();
  await b.page.getByRole("menuitem", { name: ko.message.report, exact: true }).click();
  const dialog = b.page.getByRole("dialog", { name: t(ko.report.title, { name: c.name }), exact: true });
  await dialog.getByRole("radio", { name: ko.report.reasons.SPAM, exact: true }).check();
  const filed = b.page.waitForResponse(r => new URL(r.url()).pathname === `/api/me/messages/${message.message.id}/report` && r.request().method() === "POST");
  await dialog.getByRole("button", { name: ko.report.submit, exact: true }).click();
  expect((await filed).status()).toBe(201);
  await expect(b.page.getByText(ko.report.done, { exact: true })).toBeVisible();

  // The admin (bootstrap email, as admin-door-photo.spec.ts) sees "쪽지 신고" with the snapshot.
  await ApiSession.admin(); // onboards the bootstrap admin on a fresh database
  const admin = track(await (await browser.newContext({ baseURL, viewport: DESKTOP })).newPage());
  await devLogin(admin, E2E_ADMIN_EMAIL);
  await admin.goto("/admin");
  await admin.getByRole("tab", { name: ko.admin.tabs.reports }).click();
  const row = admin.getByRole("listitem").filter({ has: admin.getByTestId("admin-report-message").filter({ hasText: `싸게 팔아요 ${run}` }) });
  await expect(row).toHaveCount(1);
  await expect(row.getByText(ko.admin.reports.messageKind, { exact: true })).toBeVisible();
  await expect(row.getByTestId("admin-report-message")).toHaveText(body);
  // FWW m8: the page formatter's locale and options, imported in Node (no /src import from the dev server) and applied
  // in the page, whose ICU differs from Node's (Node 24 writes ko-KR "AM" where Chromium writes "오전").
  const time = await admin.evaluate(({ sentAt, format }) => new Intl.DateTimeFormat(format.locale, format.options).format(new Date(sentAt)), { sentAt: message.message.createdAt, format: studioTimeFormat });
  await expect(row.getByText(t(ko.admin.reports.messageSender, { sender: c.handle, time }), { exact: true })).toBeVisible();
  await expect(row.getByText(t(ko.admin.reports.messageConversation, { id: message.conversation.id }), { exact: true })).toBeVisible();
  await row.scrollIntoViewIfNeeded();
  await shot(admin, "admin-message-report-1920");
  await admin.setViewportSize(PHONE);
  await expect(row.getByTestId("admin-report-message")).toHaveText(body);
  await row.scrollIntoViewIfNeeded();
  await shot(admin, "admin-message-report-412");
});
