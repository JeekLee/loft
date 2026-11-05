// @vitest-environment jsdom
import { cleanup, render } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { BagIcon, GearIcon } from "./index";
afterEach(cleanup);
it("original line icons inherit color and are decorative by default", () => {
  const { container } = render(
    <>
      <BagIcon />
      <GearIcon />
    </>,
  );
  const icons = container.querySelectorAll("svg");
  expect(icons.length).toBe(2);
  for (const icon of icons) {
    expect(icon.getAttribute("aria-hidden")).toBe("true");
    expect(icon.getAttribute("stroke")).toBe("currentColor");
    expect(icon.getAttribute("fill")).toBe("none");
  }
});
