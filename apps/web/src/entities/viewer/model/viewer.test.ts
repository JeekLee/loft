import { describe, expectTypeOf, it } from "vitest";

import type { Role, Viewer, ViewerNickname } from "./viewer";

/** The contract's `Viewer` (plan "REST 계약"), written out by hand: the generated type must stay exactly this. */
type ContractViewer = {
  id: string;
  email: string;
  role: "USER" | "ADMIN";
  nickname: { name: string; tag: string; display: string } | null;
  avatar: { skin: string; hairStyle: string; hairColor: string; outfit: string; accessory: string } | null;
  onboarding: "NICKNAME" | "AVATAR" | "COMPLETE";
};

describe("Viewer (generated from the OpenAPI document)", () => {
  it("is the REST contract's Viewer, both ways", () => {
    expectTypeOf<Viewer>().toEqualTypeOf<ContractViewer>();
    expectTypeOf<ContractViewer>().toExtend<Viewer>();
    expectTypeOf<Viewer>().toExtend<ContractViewer>();
    expectTypeOf<ViewerNickname>().toEqualTypeOf<NonNullable<ContractViewer["nickname"]>>();
    expectTypeOf<Role>().toEqualTypeOf<"USER" | "ADMIN">();
  });
});
