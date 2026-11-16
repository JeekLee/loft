// @vitest-environment jsdom
import { cleanup, render } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { CountBadge, countBadgeText } from "./CountBadge";

afterEach(cleanup);

it.each([[0, null], [-1, null], [1, "1"], [9, "9"], [10, "9+"], [120, "9+"]] as const)("count %i shows %s", (count, text) => {
  expect(countBadgeText(count)).toBe(text);
  const { container } = render(<CountBadge count={count} />);
  expect(container.textContent).toBe(text ?? "");
});
