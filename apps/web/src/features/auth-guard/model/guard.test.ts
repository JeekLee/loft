import { describe, expect, it } from "vitest";

import { mockViewers } from "@/shared/api/mocks";

import { type GuardAccess, guardRedirect } from "./guard";

describe("guardRedirect", () => {
  const onboarded = mockViewers.onboarded();
  const pending = mockViewers.pendingOnboarding();

  it.each<[GuardAccess, string, ReturnType<typeof guardRedirect>, ReturnType<typeof guardRedirect>, ReturnType<typeof guardRedirect>]>([
    // access, label, logged out, pending onboarding, onboarded
    ["guest", "/login", null, "/onboarding", "/"],
    ["onboarding", "/onboarding", "/login", null, "/"],
    ["member", "/ and /settings", "/login", "/onboarding", null],
  ])("%s (%s)", (access, _label, loggedOut, pendingOnboarding, member) => {
    expect(guardRedirect(access, null)).toBe(loggedOut);
    expect(guardRedirect(access, pending)).toBe(pendingOnboarding);
    expect(guardRedirect(access, onboarded)).toBe(member);
  });
});
