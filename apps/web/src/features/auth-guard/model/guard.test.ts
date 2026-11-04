import { describe, expect, it } from "vitest";

import { mockViewers } from "@/shared/api/mocks";

import { type GuardAccess, guardRedirect } from "./guard";

describe("guardRedirect", () => {
  const onboarded = mockViewers.onboarded();
  const nicknameStep = mockViewers.pendingOnboarding();
  const avatarStep = mockViewers.pendingAvatar();

  it.each<[GuardAccess, string, ...ReturnType<typeof guardRedirect>[]]>([
    // access, label, logged out, NICKNAME step, AVATAR step, COMPLETE
    ["guest", "/login", null, "/onboarding", "/onboarding", "/"],
    ["onboarding", "/onboarding", "/login", null, null, "/"],
    ["member", "/ and /settings", "/login", "/onboarding", "/onboarding", null],
    ["admin", "/admin for a USER", "/login", "/onboarding", "/onboarding", "/"],
  ])("%s (%s)", (access, _label, loggedOut, nickname, avatar, complete) => {
    expect(guardRedirect(access, null)).toBe(loggedOut);
    expect(guardRedirect(access, nicknameStep)).toBe(nickname);
    expect(guardRedirect(access, avatarStep)).toBe(avatar);
    expect(guardRedirect(access, onboarded)).toBe(complete);
  });

  it("admin lets only an onboarded ADMIN in", () => {
    expect(guardRedirect("admin", mockViewers.admin())).toBeNull();
    expect(guardRedirect("admin", { ...mockViewers.admin(), avatar: null, onboarding: "AVATAR" })).toBe("/onboarding");
  });

  it("a nickname alone is not onboarded (prod users from M1 land on the avatar step)", () => {
    const m1User = { ...mockViewers.onboarded(), avatar: null, onboarding: "AVATAR" as const };

    expect(guardRedirect("member", m1User)).toBe("/onboarding");
    expect(guardRedirect("onboarding", m1User)).toBeNull();
  });
});
