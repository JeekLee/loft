import { describe, expect, it } from "vitest";

import { defaultLanguage, i18n, t } from "./index";
import ko from "./ko.json";

describe("i18n", () => {
  it("defaults to ko", () => {
    expect(defaultLanguage).toBe("ko");
    expect(i18n.language).toBe("ko");
  });

  it("translates keys from ko.json", () => {
    expect(t("app.shortName")).toBe(ko.app.shortName);
  });

  it("labels report reasons once (report.reasons), not again under admin (final review M22)", () => {
    expect(Object.keys(ko.report.reasons).sort()).toEqual(["HARASSMENT", "OTHER", "SEXUAL", "SPAM"]);
    expect(ko.admin.reports).not.toHaveProperty("reasons");
  });
});
