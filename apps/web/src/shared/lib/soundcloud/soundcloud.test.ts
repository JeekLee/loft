import { describe, expect, it } from "vitest";
import { soundCloudSnippet } from "./index";

describe("shared SoundCloud snippet classification (R22)", () => {
  it("always rejects SNIP even with equal durations", () => {
    expect(soundCloudSnippet({ policy: "SNIP", duration: 120000, full_duration: 120000 })).toBe(true);
  });
  it.each([[25, false], [1000, false], [1001, true]])("classifies a %s ms deficit as %s", (deficit, snippet) => {
    expect(soundCloudSnippet({ policy: "ALLOW", duration: 120000, full_duration: 120000 + deficit })).toBe(snippet);
  });
});
