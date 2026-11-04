import { describe, expect, it } from "vitest";

import { defaultLanguage, i18n, t } from "./index";
import ko from "./ko.json";

describe("i18n", () => {
  it("defaults to ko", () => {
    expect(defaultLanguage).toBe("ko");
    expect(i18n.language).toBe("ko");
  });

  it("translates keys from ko.json", () => {
    expect(t("home.title")).toBe(ko.home.title);
  });
});
